package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NoraPhase {
    IDLE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING,
    ERROR
}

enum class MessageSender {
    USER,
    NORA
}

data class ExecutedAction(
    val actionType: String,
    val label: String,
    val detail: String,
    val succeeded: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: String,
    val sender: MessageSender,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val executedAction: ExecutedAction? = null,
    val isError: Boolean = false
)

data class PlannedStep(
    val actionType: String,
    val title: String,
    val target: String = "",
    val secondaryValue: String = "",
    val tertiaryValue: String = "",
    val amount: Int = -1
)

enum class StepStatus {
    PENDING,
    RUNNING,
    AWAITING_CONFIRMATION,
    DONE,
    FAILED,
    SKIPPED
}

data class WorkflowStep(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val actionType: String,
    val target: String = "",
    val secondaryValue: String = "",
    val tertiaryValue: String = "",
    val amount: Int = -1,
    val status: StepStatus = StepStatus.PENDING,
    val resultDetail: String = ""
)

data class ScreenAnnotation(
    val stepNumber: Int,
    val label: String,
    val instruction: String,
    val xPercent: Float,
    val yPercent: Float,
    val radiusPercent: Float = 0.09f
)

data class ScreenGuideResult(
    val summary: String,
    val spokenReply: String,
    val annotations: List<ScreenAnnotation>
)

data class NoraAiDecision(
    val spokenReply: String,
    val displayReply: String,
    val actionType: String = "none",
    val target: String = "",
    val secondaryValue: String = "",
    val tertiaryValue: String = "",
    val amount: Int = -1,
    val autoEnterPip: Boolean = false,
    val steps: List<PlannedStep> = emptyList()
)

data class VoiceOption(
    val id: String,
    val displayName: String,
    val localeLabel: String,
    val isNetwork: Boolean
)

enum class AiProvider(
    val displayName: String,
    val subtitle: String,
    val defaultModel: String,
    val requiresApiKey: Boolean
) {
    GEMINI(
        displayName = "Gemini (Default)",
        subtitle = "Built-in & ready after install. No account or API key required.",
        defaultModel = "gemini-3.5-flash-lite",
        requiresApiKey = false
    ),
    OPENAI(
        displayName = "ChatGPT (OpenAI)",
        subtitle = "Optional. Uses your own OpenAI API key stored only on this device.",
        defaultModel = "gpt-4o-mini",
        requiresApiKey = true
    ),
    ANTHROPIC(
        displayName = "Claude (Anthropic)",
        subtitle = "Optional. Uses your own Anthropic API key stored only on this device.",
        defaultModel = "claude-3-5-haiku-latest",
        requiresApiKey = true
    ),
    OPENROUTER(
        displayName = "OpenRouter / Custom",
        subtitle = "Optional OpenAI-compatible endpoint (Llama, Mistral, DeepSeek, local servers).",
        defaultModel = "meta-llama/llama-3.3-70b-instruct:free",
        requiresApiKey = true
    )
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val preferredProvider: String = AiProvider.GEMINI.name,
    val customInstructions: String = "",
    val subscriptionTier: String = "free",
    val subscriptionProductId: String? = null,
    val subscriptionActive: Boolean = false,
    val onboardingCompleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sender: String = MessageSender.USER.name,
    val text: String = "",
    val actionLabel: String? = null,
    val actionDetail: String? = null,
    val actionType: String? = null,
    val actionSucceeded: Boolean? = null,
    val errorFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class VoiceSettings(
    val voiceOutputEnabled: Boolean = true,
    val continuousListening: Boolean = true,
    val autoPipWhenRunning: Boolean = true,
    val dockInCornerWhenActive: Boolean = false,
    val confirmBeforeHandoff: Boolean = false,
    val speechRate: Float = 1.02f,
    val speechPitch: Float = 1.0f,
    val selectedVoiceId: String = "",
    val customInstructions: String = "",
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val openAiApiKey: String = "",
    val openAiModel: String = AiProvider.OPENAI.defaultModel,
    val anthropicApiKey: String = "",
    val anthropicModel: String = AiProvider.ANTHROPIC.defaultModel,
    val openRouterApiKey: String = "",
    val openRouterModel: String = AiProvider.OPENROUTER.defaultModel,
    val customBaseUrl: String = "https://openrouter.ai/api/v1",
    val onboardingCompleted: Boolean = false
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val mediaVolumePercent: Int = 0,
    val ringerModeLabel: String = "Normal",
    val networkLabel: String = "Unknown",
    val flashlightOn: Boolean = false,
    val hasFlashlight: Boolean = false
)

data class NoraCapability(
    val id: String,
    val title: String,
    val examplePrompt: String,
    val category: String,
    val actionType: String
)

val NoraCapabilitiesCatalog = listOf(
    NoraCapability("workflow_morning", "Multi-Step Routine", "Check my battery, turn on the flashlight, and set a 5 minute timer", "Agent", "workflow"),
    NoraCapability("torch_on", "Flashlight", "Turn on the flashlight", "Hardware", "toggle_flashlight"),
    NoraCapability("vol_up", "Volume Control", "Set media volume to 60%", "Hardware", "adjust_volume"),
    NoraCapability("timer_5", "Quick Timer", "Set a 5 minute timer", "Time", "set_timer"),
    NoraCapability("alarm_7", "Morning Alarm", "Set an alarm for 7:30 AM", "Time", "set_alarm"),
    NoraCapability("status", "Phone Status", "Check my battery and network status", "System", "device_status"),
    NoraCapability("open_wifi", "Wi-Fi Settings", "Open Wi-Fi settings", "Settings", "open_settings"),
    NoraCapability("open_bt", "Bluetooth", "Open Bluetooth settings", "Settings", "open_settings"),
    NoraCapability("open_display", "Display", "Open display settings", "Settings", "open_settings"),
    NoraCapability("open_camera", "Camera", "Open the camera", "Apps", "open_camera"),
    NoraCapability("open_chrome", "Web Browser", "Open Chrome", "Apps", "open_app"),
    NoraCapability("media_toggle", "Media Playback", "Play or pause music", "Media", "media_control"),
    NoraCapability("navigate", "Navigation", "Navigate to the nearest coffee shop", "Travel", "navigate"),
    NoraCapability("search", "Web Search", "Search the web for today's headlines", "Web", "web_search"),
    NoraCapability("dial", "Dial Number", "Dial 555-0199", "Comms", "dial_number"),
    NoraCapability("sms", "Draft Message", "Text Alex that I'm running 5 minutes late", "Comms", "send_sms"),
    NoraCapability("calendar", "Calendar Event", "Add a calendar event called Team Sync in 2 hours", "Time", "add_calendar_event"),
    NoraCapability("screen_scroll", "Scroll Screen", "Scroll down", "Touch", "screen_scroll"),
    NoraCapability("screen_tap", "Tap Button", "Tap Sign In", "Touch", "screen_tap"),
    NoraCapability("screen_back", "Go Back", "Go back", "Touch", "screen_global"),
    NoraCapability("screen_shot", "Screenshot", "Take a screenshot", "Touch", "screen_global"),
    NoraCapability("screen_read", "Read Screen", "What is on my screen?", "Touch", "read_screen"),
    NoraCapability("pip", "Float in Corner", "Go into PiP mode", "Window", "enter_pip")
)

val QuickPromptChips = listOf(
    "Check battery & set a 5m timer",
    "Turn on the flashlight",
    "Open Wi-Fi settings",
    "Play or pause music",
    "Text Alex I'm on my way",
    "Go into PiP mode"
)
