package com.example.device

import com.example.data.DeviceTelemetry
import com.example.data.NoraAiDecision
import com.example.data.PlannedStep
import java.util.Locale

/**
 * Instant (<5ms) on-device router for unambiguous direct phone commands,
 * spoken website URLs, and quick web searches.
 */
object FastCommandRouter {

    private val timerRegex = Regex(
        """(?:set|start)\s+(?:a\s+)?(\d+)\s*(second|sec|s|minute|min|m|hour|hr|h)s?\s*timer"""
    )
    private val volumePercentRegex = Regex(
        """(?:set\s+)?(?:(media|alarm|ring|ringer|notification)\s+)?volume\s+(?:to\s+)?(\d{1,3})\s*%?"""
    )
    private val openAppRegex = Regex(
        """^(?:please\s+)?(?:open|launch|start)\s+(chrome|browser|youtube|maps|google maps|spotify|gmail|email|mail|calendar|clock|calculator|photos|gallery|messages|camera|settings)$"""
    )
    private val alarmRegex = Regex(
        """(?:set|wake me up with)\s+(?:an?\s+)?alarm\s+(?:for|at)\s+(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)"""
    )
    private val websiteCommandRegex = Regex(
        """^(?:please\s+)?(?:(?:open|launch)\s+(?:chrome|the\s+browser|browser)\s+and\s+)?(?:go\s+to|visit|type\s+in|type\s+the\s+website|type|enter|navigate\s+to|browse\s+to|open\s+the\s+website|open\s+website|open\s+site|open)(?:\s+in\s+(?:chrome|browser))?\s+(.+)$"""
    )
    private val searchRegex = Regex(
        """^(?:please\s+)?(?:search(?:\s+the\s+web|\s+google|\s+on\s+google|\s+online)?\s+for|google|look\s+up)\s+(.+)$"""
    )
    private val domainPattern = Regex(
        """^(?:https?://)?(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)+(?:/[^\s]*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val tapCommandRegex = Regex(
        """^(?:please\s+)?(?:tap|click|press|hit|select)\s+(?:on\s+)?(?:the\s+)?(.+?)(?:\s+button)?$"""
    )
    private val typeIntoRegex = Regex(
        """^(?:please\s+)?type\s+(.+?)\s+(?:into|in)\s+(?:the\s+)?(.+)$"""
    )
    private val scrollRegex = Regex(
        """^(?:please\s+)?(?:scroll|swipe|page)\s+(up|down|left|right)$"""
    )

    private val commonSites = mapOf(
        "google" to "google.com",
        "youtube" to "youtube.com",
        "reddit" to "reddit.com",
        "wikipedia" to "wikipedia.org",
        "wiki" to "wikipedia.org",
        "amazon" to "amazon.com",
        "facebook" to "facebook.com",
        "instagram" to "instagram.com",
        "twitter" to "x.com",
        "x" to "x.com",
        "netflix" to "netflix.com",
        "github" to "github.com",
        "tiktok" to "tiktok.com",
        "twitch" to "twitch.tv",
        "linkedin" to "linkedin.com",
        "ebay" to "ebay.com",
        "espn" to "espn.com",
        "cnn" to "cnn.com",
        "bbc" to "bbc.com",
        "bing" to "bing.com",
        "duckduckgo" to "duckduckgo.com",
        "nytimes" to "nytimes.com",
        "spotify" to "open.spotify.com",
        "gmail" to "mail.google.com",
        "yahoo" to "yahoo.com"
    )

    fun normalizeSpokenUrl(raw: String): String? {
        var s = raw.trim().lowercase(Locale.US)
            .replace(Regex("""^(?:the\s+)?(?:website|site|url|link|page|address)\s+"""), "")
            .replace(Regex("""\s+(?:in|on)\s+(?:chrome|the\s+browser|browser)$"""), "")
            .replace(Regex("""\s+and\s+(?:hit|press)\s+(?:enter|go|search)$"""), "")
            .replace("https colon slash slash", "https://")
            .replace("http colon slash slash", "http://")
            .replace(Regex("""\s+dot\s+"""), ".")
            .replace(Regex("""\s+slash\s+"""), "/")
            .replace(Regex("""\s*\.\s*"""), ".")
            .replace(Regex("""\s*/\s*"""), "/")
            .replace(Regex("[.!?]+$"), "")
            .trim()

        if (s.isEmpty()) return null

        // Map bare site names when user explicitly says "type google" / "go to reddit"
        commonSites[s]?.let { return "https://$it" }

        // Check if it looks like a real URL or domain
        if (domainPattern.matches(s)) {
            return if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"
        }

        // Remove internal spaces only if it ends with a known TLD spoken weirdly (e.g. "google .com" -> handled above)
        val compact = s.replace(" ", "")
        if (domainPattern.matches(compact) && compact.contains(".")) {
            return if (compact.startsWith("http://") || compact.startsWith("https://")) compact else "https://$compact"
        }

        return null
    }

    fun tryResolve(rawInput: String, telemetry: DeviceTelemetry): NoraAiDecision? {
        val text = rawInput.trim().lowercase(Locale.US)
            .replace(Regex("[.!?]+$"), "")
            .trim()
        if (text.isEmpty()) return null

        // Type <text> into <field> (before generic websiteCommandRegex so field hint isn't swallowed)
        typeIntoRegex.find(text)?.let { match ->
            val value = match.groupValues[1].trim()
            val field = match.groupValues[2].trim()
            if (value.isNotEmpty() && ZenoAccessibilityService.instance != null) {
                return quick("screen_type", "Type into $field", value, "Typing into $field.", secondary = field)
            }
        }

        // Website / URL command — check BEFORE multi-step filter so "open chrome and go to youtube.com" works instantly!
        websiteCommandRegex.find(text)?.let { match ->
            val targetRaw = match.groupValues[1].trim()
            val explicitSitePhrase = text.contains("website") || text.contains("site") ||
                text.contains("type ") || text.contains("go to") || text.contains("visit") ||
                text.contains("browse to") || text.contains("dot ") || targetRaw.contains(".")

            val normalizedUrl = normalizeSpokenUrl(targetRaw)
            if (normalizedUrl != null && explicitSitePhrase) {
                val hostLabel = normalizedUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.")
                return quick(
                    type = "open_url",
                    title = "Open $hostLabel",
                    target = normalizedUrl,
                    reply = "Opening $hostLabel.",
                    autoPip = true
                )
            }
            // If user said "type <something>" without a valid domain, type into active screen field when Screen Control is enabled
            if (text.contains("type ") || text.contains("type in ") || text.contains("type the website")) {
                val cleaned = targetRaw
                    .replace(Regex("""^(?:the\s+)?(?:website|site|url|address)\s+"""), "")
                    .trim()
                if (cleaned.isNotEmpty() && !cleaned.contains(" and ")) {
                    return if (ZenoAccessibilityService.instance != null) {
                        quick(
                            type = "screen_type",
                            title = "Type \"${cleaned.take(20)}\"",
                            target = cleaned,
                            reply = "Typing $cleaned."
                        )
                    } else {
                        quick(
                            type = "web_search",
                            title = "Search $cleaned",
                            target = cleaned,
                            reply = "Searching for $cleaned in your browser.",
                            autoPip = true
                        )
                    }
                }
            }
        }

        // Bare URL typed/spoken directly (e.g. "youtube.com" or "www.reddit.com")
        val directUrl = normalizeSpokenUrl(text)
        if (directUrl != null && text.contains(".")) {
            val hostLabel = directUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.")
            return quick(
                type = "open_url",
                title = "Open $hostLabel",
                target = directUrl,
                reply = "Opening $hostLabel.",
                autoPip = true
            )
        }

        // Web search fast path
        searchRegex.find(text)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotEmpty() && !query.contains(" and then ")) {
                return quick(
                    type = "web_search",
                    title = "Search $query",
                    target = query,
                    reply = "Searching for $query.",
                    autoPip = true
                )
            }
        }

        // Skip remaining single-step fast paths for multi-step commands
        if (" and " in text || " then " in text || "," in text) return null

        // PiP mode
        if (text in setOf("pip", "pip mode", "go into pip mode", "enter pip", "enter pip mode", "float in corner", "minimize to pip", "minimize")) {
            return quick("enter_pip", "Enter PiP mode", "", "Switching to corner PiP.", autoPip = true)
        }

        // Global screen navigation actions
        when (text) {
            "go back", "press back", "navigate back", "back" ->
                return quick("screen_global", "Press Back", "back", "Going back.")
            "go home", "press home", "home screen", "go to home screen" ->
                return quick("screen_global", "Go Home", "home", "Going home.")
            "recents", "recent apps", "open recents", "app switcher" ->
                return quick("screen_global", "Open Recents", "recents", "Opening recent apps.")
            "open notifications", "show notifications", "pull down notifications" ->
                return quick("screen_global", "Notifications", "notifications", "Opening notifications.")
            "quick settings", "open quick settings", "control center" ->
                return quick("screen_global", "Quick Settings", "quick_settings", "Opening quick settings.")
            "take a screenshot", "take screenshot", "screenshot" ->
                return quick("screen_global", "Take Screenshot", "screenshot", "Taking a screenshot.")
            "press enter", "hit enter", "submit", "hit search" ->
                return quick("screen_enter", "Press Enter", "", "Pressing enter.")
        }

        // Scroll / swipe
        scrollRegex.find(text)?.let { match ->
            val dir = match.groupValues[1]
            val label = dir.replaceFirstChar { it.titlecase(Locale.US) }
            return quick("screen_scroll", "Scroll $label", dir, "Scrolling $dir.")
        }

        // Type <text> into <field> is handled before websiteCommandRegex above.

        // Tap / click / press on-screen control
        tapCommandRegex.find(text)?.let { match ->
            val label = match.groupValues[1].trim()
            if (label.isNotEmpty() && label !in setOf("play", "pause", "volume", "enter", "back", "home")) {
                return quick("screen_tap", "Tap $label", label, "Tapping $label.")
            }
        }

        // Flashlight
        if (text.contains("flashlight") || text.contains("torch")) {
            return when {
                text.contains("off") || text.contains("disable") || text.contains("stop") ->
                    quick("toggle_flashlight", "Turn off flashlight", "off", "Flashlight off.")
                text.contains("on") || text.contains("enable") || text.contains("start") ->
                    quick("toggle_flashlight", "Turn on flashlight", "on", "Flashlight on.")
                text.contains("toggle") || text.contains("flip") ->
                    quick("toggle_flashlight", "Toggle flashlight", "toggle", "Toggling flashlight.")
                else -> null
            }
        }

        // Exact volume %
        volumePercentRegex.find(text)?.let { match ->
            val stream = match.groupValues[1].ifBlank { "media" }
            val pct = (match.groupValues[2].toIntOrNull() ?: return@let).coerceIn(0, 100)
            return quick(
                type = "adjust_volume",
                title = "Set $stream volume to $pct%",
                target = "",
                reply = "$stream volume set to $pct percent.",
                secondary = stream,
                amount = pct
            )
        }

        // Relative volume
        when (text) {
            "volume up", "turn up volume", "louder", "turn it up", "raise volume" ->
                return quick("adjust_volume", "Raise volume", "up", "Turning volume up.", secondary = "media")
            "volume down", "turn down volume", "quieter", "turn it down", "lower volume" ->
                return quick("adjust_volume", "Lower volume", "down", "Turning volume down.", secondary = "media")
            "mute", "mute volume", "silence media", "mute audio" ->
                return quick("adjust_volume", "Mute volume", "mute", "Muted.", secondary = "media")
            "unmute", "unmute volume", "unmute audio" ->
                return quick("adjust_volume", "Unmute volume", "unmute", "Unmuted.", secondary = "media")
            "max volume", "full volume" ->
                return quick("adjust_volume", "Set max volume", "max", "Volume at max.", secondary = "media")
        }

        // Media controls
        when (text) {
            "play", "resume", "resume music" ->
                return quick("media_control", "Resume media", "play", "Playing.")
            "pause", "pause music", "pause media" ->
                return quick("media_control", "Pause media", "pause", "Paused.")
            "play or pause music", "play pause", "toggle music", "play music" ->
                return quick("media_control", "Play / pause media", "play_pause", "Toggled playback.")
            "next song", "next track", "skip song", "skip", "next" ->
                return quick("media_control", "Next track", "next", "Skipping ahead.")
            "previous song", "previous track", "last song" ->
                return quick("media_control", "Previous track", "previous", "Going back.")
        }

        // Battery / phone status
        if (text in setOf(
                "battery", "battery status", "check battery", "check my battery",
                "check my battery status", "check my battery and network status",
                "phone status", "device status", "status"
            )
        ) {
            val charge = if (telemetry.isCharging) "charging" else "on battery"
            val msg = "Battery is ${telemetry.batteryPercent}% ($charge), ${telemetry.networkLabel}, volume ${telemetry.mediaVolumePercent}%."
            return quick("device_status", "Read phone status", "", msg)
        }

        // Settings panels
        val settingsMap = mapOf(
            "wifi" to "wifi",
            "wi-fi" to "wifi",
            "bluetooth" to "bluetooth",
            "display" to "display",
            "brightness" to "display",
            "sound" to "sound",
            "audio" to "sound",
            "battery settings" to "battery",
            "airplane" to "airplane",
            "do not disturb" to "dnd",
            "storage" to "storage",
            "location" to "location"
        )
        if (text.contains("settings")) {
            val key = settingsMap.entries.firstOrNull { text.contains(it.key) }?.value ?: "general"
            val label = key.replaceFirstChar { it.titlecase(Locale.US) }
            return quick("open_settings", "Open $label settings", key, "Opening $label settings.", autoPip = true)
        }

        // Quick timer
        timerRegex.find(text)?.let { match ->
            val count = match.groupValues[1].toIntOrNull() ?: return@let
            val unit = match.groupValues[2]
            val seconds = when {
                unit.startsWith("h") -> count * 3600
                unit.startsWith("m") -> count * 60
                else -> count
            }.coerceAtLeast(1)
            val spokenUnit = when {
                unit.startsWith("h") -> if (count == 1) "hour" else "hours"
                unit.startsWith("m") -> if (count == 1) "minute" else "minutes"
                else -> if (count == 1) "second" else "seconds"
            }
            return quick(
                type = "set_timer",
                title = "Start $count $spokenUnit timer",
                target = "Zeno Timer",
                reply = "Starting a $count $spokenUnit timer.",
                amount = seconds,
                autoPip = true
            )
        }

        // Quick alarm
        alarmRegex.find(text)?.let { match ->
            val timeStr = match.groupValues[1].trim()
            return quick(
                type = "set_alarm",
                title = "Set alarm for $timeStr",
                target = "Zeno Alarm",
                reply = "Setting an alarm for $timeStr.",
                secondary = timeStr,
                autoPip = true
            )
        }

        // Open direct app
        openAppRegex.find(text)?.let { match ->
            val app = match.groupValues[1]
            return if (app == "camera") {
                quick("open_camera", "Open Camera", "", "Opening Camera.", autoPip = true)
            } else if (app == "settings") {
                quick("open_settings", "Open Settings", "general", "Opening Settings.", autoPip = true)
            } else {
                val display = app.replaceFirstChar { it.titlecase(Locale.US) }
                quick("open_app", "Open $display", app, "Opening $display.", autoPip = true)
            }
        }

        return null
    }

    private fun quick(
        type: String,
        title: String,
        target: String,
        reply: String,
        secondary: String = "",
        amount: Int = -1,
        autoPip: Boolean = false
    ): NoraAiDecision = NoraAiDecision(
        spokenReply = reply,
        displayReply = reply,
        actionType = type,
        target = target,
        secondaryValue = secondary,
        amount = amount,
        autoEnterPip = autoPip,
        steps = listOf(
            PlannedStep(
                actionType = type,
                title = title,
                target = target,
                secondaryValue = secondary,
                amount = amount
            )
        )
    )
}
