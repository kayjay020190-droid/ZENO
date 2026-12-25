package com.example.device

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.example.data.DeviceTelemetry
import com.example.data.ExecutedAction
import com.example.data.NoraAiDecision
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DeviceCommandExecutor"

data class CommandExecutionOutcome(
    val action: ExecutedAction?,
    val overrideSpokenReply: String? = null,
    val shouldEnterPip: Boolean = false
)

class DeviceCommandExecutor(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var torchEnabled = false

    private val torchCameraId: String? by lazy {
        runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.onFailure { Log.w(TAG, "Unable to query camera flash", it) }.getOrNull()
    }

    fun readTelemetry(): DeviceTelemetry {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val ringer = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal"
        }

        val network = runCatching {
            val caps = connectivityManager.activeNetwork?.let {
                connectivityManager.getNetworkCapabilities(it)
            }
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Connected"
            }
        }.getOrDefault("Unknown")

        return DeviceTelemetry(
            batteryPercent = percent,
            isCharging = charging,
            mediaVolumePercent = (curVol * 100) / maxVol,
            ringerModeLabel = ringer,
            networkLabel = network,
            flashlightOn = torchEnabled,
            hasFlashlight = torchCameraId != null
        )
    }

    fun execute(decision: NoraAiDecision): CommandExecutionOutcome {
        return when (decision.actionType.lowercase(Locale.US)) {
            "none", "" -> CommandExecutionOutcome(null, shouldEnterPip = decision.autoEnterPip)
            "enter_pip" -> CommandExecutionOutcome(
                ExecutedAction("enter_pip", "PiP Mode", "Floating Zeno in corner window", true),
                shouldEnterPip = true
            )
            "toggle_flashlight" -> handleFlashlight(decision.target)
            "adjust_volume" -> handleVolume(decision.target, decision.secondaryValue, decision.amount)
            "media_control" -> handleMedia(decision.target)
            "set_alarm" -> handleAlarm(decision.target, decision.secondaryValue, decision.amount)
            "set_timer" -> handleTimer(decision.target, decision.amount)
            "open_app" -> handleOpenApp(decision.target)
            "open_settings" -> handleSettings(decision.target)
            "open_camera" -> handleCamera()
            "dial_number" -> handleDial(decision.target)
            "send_sms" -> handleSms(decision.target, decision.secondaryValue)
            "send_email" -> handleEmail(decision.target, decision.secondaryValue, decision.tertiaryValue)
            "navigate" -> handleNavigate(decision.target)
            "web_search" -> handleSearch(decision.target)
            "open_url" -> handleUrl(decision.target)
            "add_calendar_event" -> handleCalendar(decision.target, decision.secondaryValue, decision.amount)
            "share_text" -> handleShare(decision.target)
            "device_status" -> handleStatus()
            "screen_tap" -> handleScreenTap(decision.target)
            "screen_tap_xy" -> handleScreenTapXY(decision.target, decision.secondaryValue)
            "screen_type" -> handleScreenType(decision.target, decision.secondaryValue)
            "screen_scroll" -> handleScreenScroll(decision.target)
            "screen_enter" -> handleScreenEnter()
            "screen_global" -> handleScreenGlobal(decision.target)
            "read_screen" -> handleReadScreen()
            else -> CommandExecutionOutcome(null)
        }
    }

    private fun handleFlashlight(mode: String): CommandExecutionOutcome {
        val id = torchCameraId ?: return CommandExecutionOutcome(
            ExecutedAction("toggle_flashlight", "Flashlight Unavailable", "No flash detected", false),
            overrideSpokenReply = "I couldn't find a flashlight on this device."
        )
        val turnOn = when (mode.lowercase(Locale.US)) {
            "on", "enable", "true" -> true
            "off", "disable", "false" -> false
            else -> !torchEnabled
        }
        return try {
            cameraManager.setTorchMode(id, turnOn)
            torchEnabled = turnOn
            val state = if (turnOn) "on" else "off"
            CommandExecutionOutcome(
                ExecutedAction("toggle_flashlight", "Flashlight ${state.uppercase(Locale.US)}", "Torch turned $state", true)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Torch error", e)
            CommandExecutionOutcome(
                ExecutedAction("toggle_flashlight", "Flashlight Error", e.localizedMessage ?: "Unavailable", false),
                overrideSpokenReply = "I couldn't control the flashlight right now."
            )
        }
    }

    private fun handleVolume(direction: String, streamName: String, amount: Int): CommandExecutionOutcome {
        val stream = when (streamName.lowercase(Locale.US)) {
            "alarm" -> AudioManager.STREAM_ALARM
            "ring", "ringer" -> AudioManager.STREAM_RING
            "notification", "notifications" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val name = streamName.ifBlank { "Media" }.replaceFirstChar { it.titlecase(Locale.US) }
        return try {
            val max = audioManager.getStreamMaxVolume(stream).coerceAtLeast(1)
            val detail = when {
                amount in 0..100 -> {
                    audioManager.setStreamVolume(stream, Math.round((amount / 100f) * max).coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
                    "$name set to $amount%"
                }
                direction.equals("up", true) || direction.equals("louder", true) -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "$name raised to ${(audioManager.getStreamVolume(stream) * 100) / max}%"
                }
                direction.equals("down", true) || direction.equals("quieter", true) -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "$name lowered to ${(audioManager.getStreamVolume(stream) * 100) / max}%"
                }
                direction.equals("max", true) -> {
                    audioManager.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                    "$name set to 100%"
                }
                direction.equals("mute", true) -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    "$name muted"
                }
                direction.equals("unmute", true) -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    "$name unmuted"
                }
                else -> "$name is at ${(audioManager.getStreamVolume(stream) * 100) / max}%"
            }
            CommandExecutionOutcome(ExecutedAction("adjust_volume", "Volume Updated", detail, true))
        } catch (e: Exception) {
            Log.e(TAG, "Volume error", e)
            CommandExecutionOutcome(
                ExecutedAction("adjust_volume", "Volume Restricted", "Blocked by system policy", false),
                overrideSpokenReply = "Android restricted changing that volume stream right now."
            )
        }
    }

    private fun handleMedia(cmd: String): CommandExecutionOutcome {
        val code = when (cmd.lowercase(Locale.US)) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return runCatching {
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
            val label = cmd.ifBlank { "Play / Pause" }.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.US) }
            CommandExecutionOutcome(ExecutedAction("media_control", "Media: $label", "Sent media command", true))
        }.getOrElse {
            CommandExecutionOutcome(ExecutedAction("media_control", "Media Failed", it.localizedMessage ?: "No active player", false))
        }
    }

    private fun handleAlarm(label: String, timeText: String, minutesFromMidnight: Int): CommandExecutionOutcome {
        val (h, m) = parseTime(timeText, minutesFromMidnight)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Zeno Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(intent)
        val timeLabel = String.format(Locale.US, "%02d:%02d", h, m)
        return CommandExecutionOutcome(
            ExecutedAction("set_alarm", if (ok) "Alarm $timeLabel" else "Clock Unavailable", label.ifBlank { "Clock alarm setup" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleTimer(label: String, seconds: Int): CommandExecutionOutcome {
        val safeSec = if (seconds > 0) seconds else 300
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Zeno Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(intent)
        val span = if (safeSec >= 60) {
            val mins = safeSec / 60
            val rem = safeSec % 60
            if (rem == 0) "${mins}m" else "${mins}m ${rem}s"
        } else "${safeSec}s"
        return CommandExecutionOutcome(
            ExecutedAction("set_timer", if (ok) "Timer $span" else "Timer Failed", label.ifBlank { "Clock timer" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleOpenApp(query: String): CommandExecutionOutcome {
        val clean = query.trim().lowercase(Locale.US)
        if (clean == "camera") return handleCamera()
        if (clean == "settings") return handleSettings("general")
        if (clean == "phone" || clean == "dialer") return handleDial("")

        val aliases = mapOf(
            "chrome" to "com.android.chrome",
            "browser" to "com.android.chrome",
            "youtube" to "com.google.android.youtube",
            "maps" to "com.google.android.apps.maps",
            "spotify" to "com.spotify.music",
            "gmail" to "com.google.android.gm",
            "mail" to "com.google.android.gm",
            "calendar" to "com.google.android.calendar",
            "clock" to "com.google.android.deskclock",
            "calculator" to "com.google.android.calculator",
            "photos" to "com.google.android.apps.photos",
            "messages" to "com.google.android.apps.messaging"
        )
        val pm = context.packageManager
        val pkg = aliases.entries.firstOrNull { clean.contains(it.key) }?.value
        if (pkg != null) {
            val intent = pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null && launch(intent)) {
                return CommandExecutionOutcome(
                    ExecutedAction("open_app", "Opened ${query.replaceFirstChar { it.titlecase(Locale.US) }}", "Zeno moved to corner PiP", true),
                    shouldEnterPip = true
                )
            }
        }

        val candidates = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val hit = candidates.firstOrNull {
            val appName = it.loadLabel(pm).toString().lowercase(Locale.US)
            clean.isNotEmpty() && (appName.contains(clean) || clean.contains(appName))
        }
        if (hit != null) {
            val intent = pm.getLaunchIntentForPackage(hit.activityInfo.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null && launch(intent)) {
                val label = hit.loadLabel(pm).toString()
                return CommandExecutionOutcome(
                    ExecutedAction("open_app", "Opened $label", "Switched to $label", true),
                    shouldEnterPip = true
                )
            }
        }

        return CommandExecutionOutcome(
            ExecutedAction("open_app", "App Not Found", "Could not find $query", false),
            overrideSpokenReply = "I couldn't find $query installed on this phone."
        )
    }

    private fun handleSettings(section: String): CommandExecutionOutcome {
        val action = when (section.lowercase(Locale.US)) {
            "wifi", "wi-fi", "internet" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery", "power" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "airplane", "flight" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "dnd", "do not disturb" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "date", "time" -> Settings.ACTION_DATE_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val ok = launch(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ||
            launch(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val name = section.ifBlank { "System" }.replaceFirstChar { it.titlecase(Locale.US) }
        return CommandExecutionOutcome(
            ExecutedAction("open_settings", "$name Settings", "Opened Android panel", ok),
            shouldEnterPip = ok
        )
    }

    private fun handleCamera(): CommandExecutionOutcome {
        val ok = launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return CommandExecutionOutcome(
            ExecutedAction("open_camera", if (ok) "Camera Opened" else "Camera Unavailable", "Ready for capture", ok),
            shouldEnterPip = ok
        )
    }

    private fun handleDial(number: String): CommandExecutionOutcome {
        val digits = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        val ok = launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return CommandExecutionOutcome(
            ExecutedAction("dial_number", if (ok) "Dialer Ready" else "Dialer Unavailable", digits.ifBlank { "Phone dialer" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleSms(recipient: String, body: String): CommandExecutionOutcome {
        val cleanRecipient = recipient.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$cleanRecipient")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(intent)
        return CommandExecutionOutcome(
            ExecutedAction("send_sms", if (ok) "Message Drafted" else "Messages Unavailable", body.ifBlank { "Review & send in Messages" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleEmail(to: String, subject: String, body: String): CommandExecutionOutcome {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            if (to.contains("@")) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(intent)
        return CommandExecutionOutcome(
            ExecutedAction("send_email", if (ok) "Email Drafted" else "Email Unavailable", subject.ifBlank { "Composer opened" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleNavigate(destination: String): CommandExecutionOutcome {
        val enc = Uri.encode(destination.ifBlank { "coffee shop" })
        val ok = launch(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ||
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ||
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return CommandExecutionOutcome(
            ExecutedAction("navigate", if (ok) "Navigation Ready" else "Maps Unavailable", destination.ifBlank { "Maps" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleSearch(query: String): CommandExecutionOutcome {
        val clean = query.ifBlank { "news today" }
        val searchUrl = "https://www.google.com/search?q=${Uri.encode(clean)}"
        val chromeSearch = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val browserSearch = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val intentSearch = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(chromeSearch) || launch(browserSearch) || launch(intentSearch)
        return CommandExecutionOutcome(
            ExecutedAction("web_search", if (ok) "Web Search" else "Search Failed", clean, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleUrl(raw: String): CommandExecutionOutcome {
        val normalized = FastCommandRouter.normalizeSpokenUrl(raw)
        if (normalized == null) {
            return handleSearch(raw)
        }

        // Copy URL to clipboard so user can also paste it manually if needed
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Zeno URL", normalized))
        }

        val uri = Uri.parse(normalized)
        val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.android.chrome")
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val defaultBrowserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val genericViewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val ok = launch(chromeIntent) || launch(defaultBrowserIntent) || launch(genericViewIntent)
        val hostLabel = normalized.removePrefix("https://").removePrefix("http://")
        return CommandExecutionOutcome(
            ExecutedAction(
                "open_url",
                if (ok) "Opened $hostLabel" else "Copied $hostLabel",
                if (ok) "Launched in browser & copied" else "No browser found — URL copied",
                ok
            ),
            shouldEnterPip = ok
        )
    }

    private fun handleCalendar(title: String, notes: String, minutesFromNow: Int): CommandExecutionOutcome {
        val start = System.currentTimeMillis() + (if (minutesFromNow > 0) minutesFromNow * 60_000L else 3_600_000L)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Zeno Event" })
            if (notes.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, notes)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = launch(intent)
        return CommandExecutionOutcome(
            ExecutedAction("add_calendar_event", if (ok) "Calendar Event" else "Calendar Unavailable", title.ifBlank { "New event" }, ok),
            shouldEnterPip = ok
        )
    }

    private fun handleShare(text: String): CommandExecutionOutcome {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val ok = launch(Intent.createChooser(send, "Share via Zeno").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return CommandExecutionOutcome(
            ExecutedAction("share_text", if (ok) "Share Sheet" else "Share Failed", text.take(48), ok),
            shouldEnterPip = ok
        )
    }

    private fun handleStatus(): CommandExecutionOutcome {
        val t = readTelemetry()
        val clock = SimpleDateFormat("h:mm a, EEEE MMM d", Locale.US).format(Date())
        val power = if (t.isCharging) "charging" else "on battery"
        val spoken = "It's $clock. Battery is at ${t.batteryPercent} percent and $power, network is ${t.networkLabel}, media volume is ${t.mediaVolumePercent} percent, and ringer is ${t.ringerModeLabel}."
        return CommandExecutionOutcome(
            ExecutedAction("device_status", "Battery ${t.batteryPercent}% • ${t.networkLabel}", "Vol ${t.mediaVolumePercent}% • ${t.ringerModeLabel}", true),
            overrideSpokenReply = spoken
        )
    }

    private fun requireAccessibility(actionType: String): Pair<ZenoAccessibilityService?, CommandExecutionOutcome?> {
        val svc = ZenoAccessibilityService.instance
        if (svc != null) return svc to null
        val hint = if (ZenoAccessibilityService.isEnabledInSettings(context)) {
            "Zeno Screen Control is still connecting. Try again in a moment."
        } else {
            "Enable Zeno Screen Control in the Voice tab under Screen Control so I can touch and interact with your screen."
        }
        return null to CommandExecutionOutcome(
            ExecutedAction(actionType, "Screen Control Off", "Enable in Voice → Screen Control", false),
            overrideSpokenReply = hint
        )
    }

    private fun handleScreenTap(label: String): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_tap")
        if (svc == null) return err!!
        val res = svc.tapByText(label)
        return CommandExecutionOutcome(
            ExecutedAction("screen_tap", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleScreenTapXY(xStr: String, yStr: String): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_tap_xy")
        if (svc == null) return err!!
        val x = xStr.toFloatOrNull() ?: 0.5f
        val y = yStr.toFloatOrNull() ?: 0.5f
        val res = svc.tapAtPercent(x, y)
        return CommandExecutionOutcome(
            ExecutedAction("screen_tap_xy", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleScreenType(text: String, fieldHint: String): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_type")
        if (svc == null) return err!!
        val res = svc.typeText(text, fieldHint)
        return CommandExecutionOutcome(
            ExecutedAction("screen_type", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleScreenScroll(direction: String): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_scroll")
        if (svc == null) return err!!
        val res = svc.scroll(direction.ifBlank { "down" })
        return CommandExecutionOutcome(
            ExecutedAction("screen_scroll", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleScreenEnter(): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_enter")
        if (svc == null) return err!!
        val res = svc.pressEnter()
        return CommandExecutionOutcome(
            ExecutedAction("screen_enter", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleScreenGlobal(action: String): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("screen_global")
        if (svc == null) return err!!
        val res = svc.performGlobal(action)
        return CommandExecutionOutcome(
            ExecutedAction("screen_global", res.title, res.detail, res.succeeded),
            overrideSpokenReply = res.spokenFeedback
        )
    }

    private fun handleReadScreen(): CommandExecutionOutcome {
        val (svc, err) = requireAccessibility("read_screen")
        if (svc == null) return err!!
        val summary = svc.readScreenElements(maxItems = 18)
        return if (summary.isBlank()) {
            CommandExecutionOutcome(
                ExecutedAction("read_screen", "Screen Empty", "No readable controls outside Zeno", false),
                overrideSpokenReply = "Switch to another app and I can read and tap what's on screen."
            )
        } else {
            val readable = summary
                .replace("[btn]", "")
                .replace("[input]", "text field")
                .replace("[list]", "")
                .replace("[txt]", "")
                .replace(" | ", ", ")
                .take(260)
            CommandExecutionOutcome(
                ExecutedAction("read_screen", "Read Screen", summary.take(80), true),
                overrideSpokenReply = "On screen I see: $readable"
            )
        }
    }

    private fun parseTime(text: String, minutesFromMidnight: Int): Pair<Int, Int> {
        if (minutesFromMidnight in 0..1439) return (minutesFromMidnight / 60) to (minutesFromMidnight % 60)
        val match = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""").find(text.lowercase(Locale.US))
        if (match != null) {
            var h = match.groupValues[1].toIntOrNull() ?: 7
            val m = (match.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
            val ap = match.groupValues[3]
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            return h.coerceIn(0, 23) to m
        }
        return 7 to 30
    }

    private fun launch(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.w(TAG, "Cannot launch ${intent.action}", e)
        false
    }
}
