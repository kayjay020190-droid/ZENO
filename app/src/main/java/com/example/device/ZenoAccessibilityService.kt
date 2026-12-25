package com.example.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

private const val TAG = "ZenoA11yService"

data class TouchActionResult(
    val succeeded: Boolean,
    val title: String,
    val detail: String,
    val spokenFeedback: String? = null
)

/**
 * AccessibilityService enabling Zeno to inspect visible UI elements and perform
 * user-requested taps, text entry, swipes/scrolls, and global navigation across apps.
 */
class ZenoAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ZenoAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isEnabledInSettings(context: Context): Boolean {
            return runCatching {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val target = ComponentName(context, ZenoAccessibilityService::class.java)
                val shortName = target.flattenToShortString()
                val fullName = target.flattenToString()
                enabledServices.split(':').any {
                    it.equals(shortName, ignoreCase = true) ||
                        it.equals(fullName, ignoreCase = true)
                }
            }.getOrDefault(false)
        }
    }

    @Volatile
    private var lastPackageName: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(TAG, "Zeno Screen Control connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            lastPackageName = pkg
        }
    }

    override fun onInterrupt() {
        // No continuous feedback loop to interrupt
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        _isConnected.value = false
        Log.i(TAG, "Zeno Screen Control unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    /**
     * Collects a compact snapshot of visible interactive/text elements on the active window
     * so Zeno can target controls accurately without capturing raw screenshots.
     */
    fun readScreenElements(maxItems: Int = 28): String {
        val root = rootInActiveWindow ?: return ""
        val results = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return ""

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || results.size >= maxItems) return
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.trim().orEmpty()
                } else ""
                val rawLabel = when {
                    text.isNotBlank() -> text
                    desc.isNotBlank() -> desc
                    hint.isNotBlank() -> hint
                    else -> ""
                }.replace('\n', ' ').take(48)

                if (rawLabel.isNotBlank()) {
                    val tag = when {
                        node.isEditable -> "input"
                        node.isClickable || hasClickableParent(node) -> "btn"
                        node.isScrollable -> "list"
                        else -> "txt"
                    }
                    val entry = "[$tag] $rawLabel"
                    if (seen.add(entry.lowercase(Locale.US))) {
                        results.add(entry)
                    }
                }
            }
            for (i in 0 until node.childCount) {
                if (results.size >= maxItems) break
                val child = node.getChild(i)
                traverse(child, depth + 1)
            }
        }

        traverse(root, 0)
        if (results.isEmpty()) return ""
        return "Active app ($pkg): " + results.joinToString(" | ")
    }

    fun tapByText(rawTarget: String): TouchActionResult {
        val query = rawTarget.trim().lowercase(Locale.US)
        if (query.isEmpty()) {
            return TouchActionResult(false, "Tap Failed", "No target label provided", "Tell me what to tap.")
        }

        val root = rootInActiveWindow ?: return TouchActionResult(
            false,
            "No Active Window",
            "Couldn't read the current screen",
            "I couldn't access the current screen."
        )

        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        fun scoreAndCollect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18) return
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
                } else ""
                val bestText = listOf(text, desc, hint).firstOrNull { it.isNotEmpty() }.orEmpty()
                if (bestText.isNotEmpty()) {
                    val score = when {
                        text == query || desc == query -> 100
                        hint == query -> 95
                        text.startsWith(query) || desc.startsWith(query) -> 80
                        text.contains(query) || desc.contains(query) || hint.contains(query) -> 60
                        query.contains(text) && text.length >= 3 -> 45
                        query.contains(desc) && desc.length >= 3 -> 45
                        else -> 0
                    }
                    if (score > 0) {
                        val clickableBonus = if (node.isClickable || hasClickableParent(node)) 15 else 0
                        val editableBonus = if (node.isEditable) 10 else 0
                        candidates.add(node to (score + clickableBonus + editableBonus))
                    }
                }
            }
            for (i in 0 until node.childCount) {
                scoreAndCollect(node.getChild(i), depth + 1)
            }
        }

        scoreAndCollect(root, 0)
        val best = candidates.maxByOrNull { it.second }?.first
        if (best == null) {
            return TouchActionResult(
                false,
                "Target Not Found",
                "Couldn't find \"$rawTarget\" on screen",
                "I couldn't find $rawTarget on this screen."
            )
        }

        // Try direct ACTION_CLICK on node or clickable ancestor
        var clickable: AccessibilityNodeInfo? = best
        var hops = 0
        while (clickable != null && hops < 4) {
            if (clickable.isClickable) {
                if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return TouchActionResult(true, "Tapped $rawTarget", "Clicked matching control")
                }
                break
            }
            clickable = clickable.parent
            hops++
        }

        // Fallback: dispatch a real coordinate tap at node center bounds
        val rect = Rect()
        best.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            val tapped = dispatchTap(rect.exactCenterX(), rect.exactCenterY())
            return if (tapped) {
                TouchActionResult(true, "Tapped $rawTarget", "Dispatched touch at (${rect.centerX()}, ${rect.centerY()})")
            } else {
                TouchActionResult(false, "Tap Blocked", "System blocked gesture dispatch", "Android blocked that tap.")
            }
        }

        return TouchActionResult(false, "Tap Failed", "Couldn't click \"$rawTarget\"", "I couldn't tap $rawTarget.")
    }

    fun tapAtPercent(xPercent: Float, yPercent: Float): TouchActionResult {
        val (w, h) = getScreenSizePx()
        val x = (xPercent.coerceIn(0.02f, 0.98f) * w)
        val y = (yPercent.coerceIn(0.02f, 0.98f) * h)
        val ok = dispatchTap(x, y)
        return if (ok) {
            TouchActionResult(true, "Tapped Screen", "Touch at (${x.toInt()}, ${y.toInt()})")
        } else {
            TouchActionResult(false, "Tap Failed", "Could not dispatch touch gesture")
        }
    }

    fun typeText(text: String, fieldHint: String = ""): TouchActionResult {
        if (text.isEmpty()) {
            return TouchActionResult(false, "Type Failed", "No text provided")
        }
        val root = rootInActiveWindow ?: return TouchActionResult(
            false,
            "No Active Window",
            "Couldn't read the current screen",
            "I couldn't access the current screen."
        )

        val targetNode = findEditableNode(root, fieldHint)
        if (targetNode != null) {
            // Focus and click the field first so apps attach their IME/input state
            targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return TouchActionResult(true, "Typed Text", text.take(40))
            }

            // Clipboard paste fallback for apps that reject ACTION_SET_TEXT
            copyToClipboard(text)
            if (targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                return TouchActionResult(true, "Pasted Text", text.take(40))
            }
        }

        // Still place in clipboard so user can paste cleanly
        copyToClipboard(text)
        return TouchActionResult(
            false,
            "No Input Field",
            "Copied \"${text.take(32)}\" to clipboard",
            "I didn't find an active text box, so I copied it to your clipboard."
        )
    }

    fun pressEnter(): TouchActionResult {
        val root = rootInActiveWindow ?: return TouchActionResult(false, "No Active Window", "Screen unavailable")
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root, "")
        if (focused != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ok = focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            if (ok) {
                return TouchActionResult(true, "Pressed Enter", "Submitted active field")
            }
        }
        return TouchActionResult(false, "Enter Unavailable", "No submittable field found")
    }

    fun scroll(direction: String): TouchActionResult {
        val dir = direction.trim().lowercase(Locale.US)
        val (w, h) = getScreenSizePx()
        val cx = w * 0.5f
        val cy = h * 0.5f

        val path = Path()
        when (dir) {
            "up", "top" -> {
                // Swipe finger downward to scroll content up
                path.moveTo(cx, h * 0.30f)
                path.lineTo(cx, h * 0.78f)
            }
            "left" -> {
                // Swipe finger rightward to reveal content on the left
                path.moveTo(w * 0.18f, cy)
                path.lineTo(w * 0.84f, cy)
            }
            "right" -> {
                // Swipe finger leftward to reveal content on the right
                path.moveTo(w * 0.84f, cy)
                path.lineTo(w * 0.18f, cy)
            }
            else -> {
                // Default "down": swipe finger upward to scroll content down
                path.moveTo(cx, h * 0.76f)
                path.lineTo(cx, h * 0.28f)
            }
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = dispatchGesture(gesture, null, null)
        if (ok) {
            val label = dir.ifBlank { "down" }.replaceFirstChar { it.titlecase(Locale.US) }
            return TouchActionResult(true, "Scrolled $label", "Swiped screen $dir")
        }

        // Accessibility node scroll fallback
        val root = rootInActiveWindow
        val scrollable = root?.let { findScrollableNode(it) }
        val action = if (dir == "up" || dir == "left") {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        val fallbackOk = scrollable?.performAction(action) == true
        return TouchActionResult(
            fallbackOk,
            if (fallbackOk) "Scrolled" else "Scroll Failed",
            if (fallbackOk) "Scrolled active list" else "Could not scroll this screen"
        )
    }

    fun performGlobal(actionName: String): TouchActionResult {
        val key = actionName.trim().lowercase(Locale.US)
        val (globalAction, label) = when (key) {
            "back" -> GLOBAL_ACTION_BACK to "Back"
            "home" -> GLOBAL_ACTION_HOME to "Home"
            "recents", "recent", "apps", "switcher" -> GLOBAL_ACTION_RECENTS to "Recents"
            "notifications", "notification" -> GLOBAL_ACTION_NOTIFICATIONS to "Notifications"
            "quick_settings", "settings_shade" -> GLOBAL_ACTION_QUICK_SETTINGS to "Quick Settings"
            "screenshot", "capture" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_TAKE_SCREENSHOT to "Screenshot"
                } else {
                    return TouchActionResult(false, "Screenshot Unavailable", "Requires Android 9+")
                }
            }
            "lock", "lock_screen" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_LOCK_SCREEN to "Lock Screen"
                } else {
                    return TouchActionResult(false, "Lock Unavailable", "Requires Android 9+")
                }
            }
            else -> return TouchActionResult(false, "Unknown Action", "Unsupported navigation action: $actionName")
        }

        val ok = performGlobalAction(globalAction)
        return TouchActionResult(
            ok,
            if (ok) label else "$label Failed",
            if (ok) "Performed system $label" else "System declined $label"
        )
    }

    private fun dispatchTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 65L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun findEditableNode(root: AccessibilityNodeInfo, fieldHint: String): AccessibilityNodeInfo? {
        val hintLower = fieldHint.trim().lowercase(Locale.US)
        if (hintLower.isEmpty()) {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && (focused.isEditable || focused.className?.toString()?.contains("EditText", true) == true)) {
                return focused
            }
        }

        val editables = mutableListOf<AccessibilityNodeInfo>()
        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18) return
            if (node.isVisibleToUser && (node.isEditable || node.className?.toString()?.contains("EditText", true) == true)) {
                editables.add(node)
            }
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), depth + 1)
            }
        }
        collect(root, 0)
        if (editables.isEmpty()) return null

        if (hintLower.isNotEmpty()) {
            val matched = editables.firstOrNull { node ->
                val text = node.text?.toString()?.lowercase(Locale.US).orEmpty()
                val desc = node.contentDescription?.toString()?.lowercase(Locale.US).orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.lowercase(Locale.US).orEmpty()
                } else ""
                text.contains(hintLower) || desc.contains(hintLower) || hint.contains(hintLower)
            }
            if (matched != null) return matched
        }

        return editables.firstOrNull { it.isFocused } ?: editables.first()
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isScrollable && root.isVisibleToUser) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val hit = findScrollableNode(child)
            if (hit != null) return hit
        }
        return null
    }

    private fun hasClickableParent(node: AccessibilityNodeInfo): Boolean {
        var cur = node.parent
        var hops = 0
        while (cur != null && hops < 3) {
            if (cur.isClickable) return true
            cur = cur.parent
            hops++
        }
        return false
    }

    private fun copyToClipboard(text: String) {
        runCatching {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Zeno Input", text))
        }
    }

    @Suppress("DEPRECATION")
    private fun getScreenSizePx(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width().coerceAtLeast(1) to b.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }
}
