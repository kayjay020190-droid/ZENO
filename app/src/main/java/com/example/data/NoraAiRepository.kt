package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "ZenoAiRepository"
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 22_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class NoraAiRepository {

    private val actionEnum = listOf(
        "none",
        "toggle_flashlight",
        "adjust_volume",
        "media_control",
        "set_alarm",
        "set_timer",
        "open_app",
        "open_settings",
        "open_camera",
        "dial_number",
        "send_sms",
        "send_email",
        "navigate",
        "web_search",
        "open_url",
        "add_calendar_event",
        "share_text",
        "device_status",
        "enter_pip",
        "screen_tap",
        "screen_type",
        "screen_scroll",
        "screen_enter",
        "screen_global",
        "read_screen"
    )

    private val plannedStepSchema = Schema.obj(
        properties = mapOf(
            "actionType" to Schema.enumeration(
                values = actionEnum.filter { it != "none" },
                description = "Device action to execute in this step."
            ),
            "title" to Schema.string(description = "Short 2-5 word label describing this step."),
            "target" to Schema.string(description = "Primary parameter (app name, on/off, up/down/mute, query, phone number, URL, destination, settings section, or alarm/timer label)."),
            "secondaryValue" to Schema.string(description = "Optional second parameter (stream name, alarm time like 07:30, sms body, email subject, event notes)."),
            "tertiaryValue" to Schema.string(description = "Optional third parameter (email body)."),
            "amount" to Schema.integer(description = "Optional numeric value (volume 0-100, timer seconds, alarm minutes from midnight, or calendar minutes from now). Use -1 if unused.")
        ),
        optionalProperties = listOf("secondaryValue", "tertiaryValue", "amount")
    )

    private val commandResponseSchema = Schema.obj(
        properties = mapOf(
            "spokenReply" to Schema.string(description = "Concise, natural voice reply (1-2 sentences) with no markdown."),
            "displayReply" to Schema.string(description = "Clear on-screen reply matching the spoken response."),
            "autoEnterPip" to Schema.boolean(description = "True if the user asks to go into PiP/floating corner mode or if launching an external app while running."),
            "steps" to Schema.array(
                items = plannedStepSchema,
                description = "Ordered list of 0 to 5 concrete device actions to execute. Empty list for pure conversation."
            )
        )
    )

    private val annotationItemSchema = Schema.obj(
        properties = mapOf(
            "stepNumber" to Schema.integer(description = "Sequential step number starting from 1."),
            "label" to Schema.string(description = "Short 1-3 word callout badge."),
            "instruction" to Schema.string(description = "Clear instruction telling the user what to tap or do here."),
            "xPercent" to Schema.double(description = "Normalized horizontal position 0.0 (left) to 1.0 (right)."),
            "yPercent" to Schema.double(description = "Normalized vertical position 0.0 (top) to 1.0 (bottom)."),
            "radiusPercent" to Schema.double(description = "Highlight ring radius relative to image width, typically 0.06 to 0.14.")
        )
    )

    private val screenGuideSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Brief 1-sentence summary of what is visible on screen."),
            "spokenReply" to Schema.string(description = "Friendly spoken walkthrough guiding the user step-by-step."),
            "annotations" to Schema.array(
                items = annotationItemSchema,
                description = "1 to 5 visual highlight callouts pointing directly at relevant UI elements."
            )
        )
    )

    private val commandSystemInstruction: Content = content {
        text(
            """
            You are Zeno, an instant voice-first AI phone assistant.
            Reply in 1 crisp, natural sentence (zero markdown).
            Break device requests into 0-5 ordered `steps`:
            toggle_flashlight(target: on|off|toggle), adjust_volume(target: up|down|max|mute|unmute, secondaryValue: media|alarm|ring|notification, amount: 0..100|-1),
            media_control(target: play_pause|play|pause|next|previous|stop), set_alarm(target: label, secondaryValue: time, amount: minsFromMidnight|-1),
            set_timer(target: label, amount: seconds), open_app(target: appName), open_settings(target: wifi|bluetooth|display|sound|battery|airplane|dnd|date|storage|apps|location|general),
            open_camera, dial_number(target: digits), send_sms(target: digits, secondaryValue: body), send_email(target: email, secondaryValue: subject, tertiaryValue: body),
            navigate(target: destination), web_search(target: query), open_url(target: https://domain.tld), add_calendar_event(target: title, secondaryValue: notes, amount: minsFromNow|-1),
            share_text(target: text), device_status, enter_pip,
            screen_tap(target: visibleButtonOrText), screen_type(target: textToType, secondaryValue: optionalFieldHint),
            screen_scroll(target: down|up|left|right), screen_enter,
            screen_global(target: back|home|recents|notifications|quick_settings|screenshot), read_screen.
            When asked to type, visit, go to, or open a website (even "open Chrome and go to X"), emit ONE open_url step with the full https:// URL instead of opening Chrome separately.
            Use screen_tap / screen_type / screen_scroll / screen_global to directly touch and interact with the user's screen when Screen Control is enabled.
            Empty `steps` for pure conversation. Adapt cleanly when steered mid-workflow.
            """.trimIndent()
        )
    }

    private val visionSystemInstruction: Content = content {
        text(
            """
            You are Zeno's visual screen guide. Inspect the screenshot carefully and return 1 to 5 accurate normalized annotation circles pointing directly at relevant UI elements.
            Coordinates xPercent and yPercent MUST be 0.0 to 1.0 (0,0 top-left, 1,1 bottom-right).
            Keep spokenReply warm, clear, and concise (1-2 sentences, no markdown).
            """.trimIndent()
        )
    }

    private fun buildCommandModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = commandSystemInstruction,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandResponseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun buildVisionModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = visionSystemInstruction,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenGuideSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCommandModel by lazy {
        // Ultra-low-latency model for instant voice responses
        buildCommandModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }
    private val fallbackCommandModel by lazy {
        buildCommandModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }
    private val primaryVisionModel by lazy {
        buildVisionModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }
    private val fallbackVisionModel by lazy {
        buildVisionModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planAndRespond(
        userText: String,
        history: List<ChatMessage>,
        telemetry: DeviceTelemetry,
        customInstructions: String,
        activeWorkflowSummary: String,
        screenSnapshot: String = ""
    ): NoraAiDecision {
        val recentContext = history.takeLast(4).joinToString("\n") { msg ->
            val who = if (msg.sender == MessageSender.USER) "User" else "Zeno"
            "$who: ${msg.text}"
        }
        val prompt = buildString {
            appendLine("Status: bat=${telemetry.batteryPercent}%, chg=${telemetry.isCharging}, net=${telemetry.networkLabel}, vol=${telemetry.mediaVolumePercent}%, ring=${telemetry.ringerModeLabel}, torch=${telemetry.flashlightOn}.")
            if (screenSnapshot.isNotBlank()) {
                appendLine("Screen: $screenSnapshot")
            }
            if (customInstructions.isNotBlank()) {
                appendLine("Rules: $customInstructions")
            }
            if (activeWorkflowSummary.isNotBlank()) {
                appendLine("Steering active workflow: $activeWorkflowSummary")
            }
            if (recentContext.isNotBlank()) {
                appendLine("Recent:")
                appendLine(recentContext)
            }
            append("Request: $userText")
        }

        val jsonText = runWithFallback(primaryCommandModel, fallbackCommandModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI returned an empty response.")
        }

        val root = JSONObject(jsonText)
        val spoken = root.optString("spokenReply", "Done.").trim()
        val display = root.optString("displayReply", spoken).trim()
        val autoPip = root.optBoolean("autoEnterPip", false)

        val stepsArray = root.optJSONArray("steps")
        val parsedSteps = mutableListOf<PlannedStep>()
        if (stepsArray != null) {
            for (i in 0 until stepsArray.length().coerceAtMost(5)) {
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

    suspend fun analyzeScreenshotWithAnnotations(
        bitmap: Bitmap,
        question: String
    ): ScreenGuideResult {
        val safeBitmap = scaleDownIfNeeded(bitmap, maxDim = 1280)
        val inputContent = content {
            image(safeBitmap)
            text(
                question.ifBlank {
                    "Analyze this screen and annotate the most important interactive elements with step-by-step guidance."
                }
            )
        }

        val jsonText = runWithFallback(primaryVisionModel, fallbackVisionModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Vision model returned an empty response.")
        }

        val root = JSONObject(jsonText)
        val summary = root.optString("summary", "Screen analyzed.").trim()
        val spoken = root.optString("spokenReply", summary).trim()
        val arr = root.optJSONArray("annotations")
        val annotations = mutableListOf<ScreenAnnotation>()
        if (arr != null) {
            for (i in 0 until arr.length().coerceAtMost(6)) {
                val item = arr.optJSONObject(i) ?: continue
                annotations += ScreenAnnotation(
                    stepNumber = item.optInt("stepNumber", i + 1),
                    label = item.optString("label", "Step ${i + 1}").trim(),
                    instruction = item.optString("instruction", "").trim(),
                    xPercent = item.optDouble("xPercent", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                    yPercent = item.optDouble("yPercent", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                    radiusPercent = item.optDouble("radiusPercent", 0.085).toFloat().coerceIn(0.045f, 0.18f)
                )
            }
        }
        return ScreenGuideResult(
            summary = summary,
            spokenReply = spoken,
            annotations = annotations
        )
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return source
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true
        )
    }
}
