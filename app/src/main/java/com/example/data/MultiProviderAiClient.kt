package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional BYO-key HTTP client for ChatGPT (OpenAI), Claude (Anthropic), and
 * OpenRouter / custom OpenAI-compatible endpoints.
 *
 * Keys are supplied exclusively by the user at runtime and stored only on-device.
 * Gemini remains the built-in default via Firebase AI Logic.
 */
class MultiProviderAiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val sharedSystemPrompt = """
        You are Zeno, an instant voice-first AI phone assistant.
        Respond strictly with a single valid JSON object (no markdown fences) having these keys:
        {
          "spokenReply": "1 crisp natural sentence, no markdown",
          "displayReply": "matching text reply",
          "autoEnterPip": false,
          "steps": [
            {
              "actionType": "toggle_flashlight|adjust_volume|media_control|set_alarm|set_timer|open_app|open_settings|open_camera|dial_number|send_sms|send_email|navigate|web_search|open_url|add_calendar_event|share_text|device_status|enter_pip|screen_tap|screen_type|screen_scroll|screen_enter|screen_global|read_screen",
              "title": "2-5 word label",
              "target": "parameter",
              "secondaryValue": "",
              "tertiaryValue": "",
              "amount": -1
            }
          ]
        }
        When asked to type, visit, go to, or open a website (even "open Chrome and go to X"), emit ONE open_url step with the full https:// URL.
        Use empty steps [] for pure conversation.
    """.trimIndent()

    suspend fun planAndRespond(
        provider: AiProvider,
        settings: VoiceSettings,
        userText: String,
        history: List<ChatMessage>,
        telemetry: DeviceTelemetry,
        customInstructions: String,
        activeWorkflowSummary: String,
        screenSnapshot: String
    ): NoraAiDecision = withContext(Dispatchers.IO) {
        val contextPrompt = buildUserPrompt(
            userText = userText,
            history = history,
            telemetry = telemetry,
            customInstructions = customInstructions,
            activeWorkflowSummary = activeWorkflowSummary,
            screenSnapshot = screenSnapshot
        )

        val rawResponse = when (provider) {
            AiProvider.GEMINI -> error("Gemini must be routed through NoraAiRepository (Firebase AI Logic).")
            AiProvider.OPENAI -> {
                val key = sanitizeApiKey(settings.openAiApiKey)
                if (key.isEmpty()) throw IllegalStateException("Add your OpenAI API key in Voice → AI Provider, or switch back to Gemini.")
                callOpenAiCompatible(
                    endpointUrl = "https://api.openai.com/v1/chat/completions",
                    apiKey = key,
                    model = settings.openAiModel.ifBlank { AiProvider.OPENAI.defaultModel },
                    userPrompt = contextPrompt,
                    providerName = "OpenAI",
                    forceJsonObject = true
                )
            }
            AiProvider.ANTHROPIC -> {
                val key = sanitizeApiKey(settings.anthropicApiKey)
                if (key.isEmpty()) throw IllegalStateException("Add your Anthropic API key in Voice → AI Provider, or switch back to Gemini.")
                callAnthropic(
                    apiKey = key,
                    model = settings.anthropicModel.ifBlank { AiProvider.ANTHROPIC.defaultModel },
                    userPrompt = contextPrompt
                )
            }
            AiProvider.OPENROUTER -> {
                val key = sanitizeApiKey(settings.openRouterApiKey)
                val base = validateBaseUrl(settings.customBaseUrl.ifBlank { "https://openrouter.ai/api/v1" })
                val isLocal = base.startsWith("http://127.0.0.1") || base.startsWith("http://10.0.2.2") || base.startsWith("http://localhost")
                if (key.isEmpty() && !isLocal) {
                    throw IllegalStateException("Add your OpenRouter / endpoint API key in Voice → AI Provider, or switch back to Gemini.")
                }
                callOpenAiCompatible(
                    endpointUrl = "$base/chat/completions",
                    apiKey = key,
                    model = settings.openRouterModel.ifBlank { AiProvider.OPENROUTER.defaultModel },
                    userPrompt = contextPrompt,
                    providerName = "Custom Provider",
                    forceJsonObject = false
                )
            }
        }

        parseDecisionJson(rawResponse)
    }

    internal fun validateBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        val lower = trimmed.lowercase()
        val isLocalHttp = lower.startsWith("http://localhost") ||
            lower.startsWith("http://127.0.0.1") ||
            lower.startsWith("http://10.0.2.2")
        val isHttps = lower.startsWith("https://")
        if (!isHttps && !isLocalHttp) {
            throw IllegalArgumentException("Custom endpoint URL must use HTTPS (except localhost).")
        }
        val withoutScheme = trimmed.substringAfter("://", "")
        val hostPart = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (hostPart.isBlank() || hostPart.contains(' ')) {
            throw IllegalArgumentException("Custom endpoint URL is missing a valid host.")
        }
        return trimmed
    }

    private fun sanitizeApiKey(raw: String): String =
        raw.replace("\r", "").replace("\n", "").trim()

    private fun callOpenAiCompatible(
        endpointUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        providerName: String,
        forceJsonObject: Boolean
    ): String {
        val bodyJson = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", sharedSystemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )
            put("temperature", 0.3)
            if (forceJsonObject) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw mapHttpError(providerName, resp.code)
            }
            val root = JSONObject(raw)
            val content = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            if (content.isBlank()) throw IllegalStateException("$providerName returned an empty response.")
            return content
        }
    }

    private fun callAnthropic(
        apiKey: String,
        model: String,
        userPrompt: String
    ): String {
        val bodyJson = JSONObject().apply {
            put("model", model)
            put("max_tokens", 1024)
            put("system", sharedSystemPrompt)
            put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt))
            )
        }

        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw mapHttpError("Claude", resp.code)
            }
            val root = JSONObject(raw)
            val content = root.optJSONArray("content")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
            if (content.isBlank()) throw IllegalStateException("Claude returned an empty response.")
            return content
        }
    }

    private fun mapHttpError(providerName: String, code: Int): IllegalStateException = when (code) {
        401, 403 -> IllegalStateException("$providerName rejected your API key (HTTP $code). Check your key or switch to Gemini.")
        429 -> IllegalStateException("$providerName rate limit reached (HTTP 429). Try again shortly or switch to Gemini.")
        404 -> IllegalStateException("$providerName model or endpoint was not found (HTTP 404).")
        else -> IllegalStateException("$providerName request failed (HTTP $code). You can switch back to Gemini anytime.")
    }

    private fun buildUserPrompt(
        userText: String,
        history: List<ChatMessage>,
        telemetry: DeviceTelemetry,
        customInstructions: String,
        activeWorkflowSummary: String,
        screenSnapshot: String
    ): String = buildString {
        appendLine("Status: bat=${telemetry.batteryPercent}%, chg=${telemetry.isCharging}, net=${telemetry.networkLabel}, vol=${telemetry.mediaVolumePercent}%, ring=${telemetry.ringerModeLabel}, torch=${telemetry.flashlightOn}.")
        if (screenSnapshot.isNotBlank()) appendLine("Screen: $screenSnapshot")
        if (customInstructions.isNotBlank()) appendLine("Rules: $customInstructions")
        if (activeWorkflowSummary.isNotBlank()) appendLine("Steering active workflow: $activeWorkflowSummary")
        val recent = history.takeLast(4).joinToString("\n") {
            val who = if (it.sender == MessageSender.USER) "User" else "Zeno"
            "$who: ${it.text}"
        }
        if (recent.isNotBlank()) {
            appendLine("Recent:")
            appendLine(recent)
        }
        append("Request: $userText")
    }

    internal fun parseDecisionJson(rawText: String): NoraAiDecision {
        val cleaned = extractJsonObject(rawText)
        val root = JSONObject(cleaned)
        val spoken = root.optString("spokenReply", "Done.").trim()
        val display = root.optString("displayReply", spoken).trim()
        val autoPip = root.optBoolean("autoEnterPip", false)

        val stepsArray = root.optJSONArray("steps")
        val parsedSteps = mutableListOf<PlannedStep>()
        if (stepsArray != null) {
            for (i in 0 until stepsArray.length()) {
                if (parsedSteps.size >= 5) break
                val obj = stepsArray.optJSONObject(i) ?: continue
                val type = obj.optString("actionType", "").trim()
                if (type.isBlank() || type == "none") continue
                parsedSteps += PlannedStep(
                    actionType = type,
                    title = obj.optString("title", type.replace('_', ' ')).trim(),
                    target = obj.optString("target", "").trim(),
                    secondaryValue = obj.optString("secondaryValue", "").trim(),
                    tertiaryValue = obj.optString("tertiaryValue", "").trim(),
                    amount = obj.optInt("amount", -1)
                )
            }
        }
        val first = parsedSteps.firstOrNull()
        return NoraAiDecision(
            spokenReply = spoken,
            displayReply = display.ifBlank { spoken },
            actionType = first?.actionType ?: "none",
            target = first?.target.orEmpty(),
            secondaryValue = first?.secondaryValue.orEmpty(),
            tertiaryValue = first?.tertiaryValue.orEmpty(),
            amount = first?.amount ?: -1,
            autoEnterPip = autoPip,
            steps = parsedSteps
        )
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start >= 0 && end > start) return trimmed.substring(start, end + 1)
        // Graceful plain-text fallback for smaller compatible models that reply without JSON
        return JSONObject()
            .put("spokenReply", trimmed.take(280))
            .put("displayReply", trimmed)
            .put("autoEnterPip", false)
            .put("steps", JSONArray())
            .toString()
    }
}
