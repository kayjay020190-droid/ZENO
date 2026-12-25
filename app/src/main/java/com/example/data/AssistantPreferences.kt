package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.noraPrefs: DataStore<Preferences> by preferencesDataStore(name = "nora_prefs_v1")

class AssistantPreferences(private val context: Context) {

    private val voiceOutputKey = booleanPreferencesKey("voice_out")
    private val handsFreeKey = booleanPreferencesKey("hands_free")
    private val autoPipKey = booleanPreferencesKey("auto_pip")
    private val cornerDockKey = booleanPreferencesKey("corner_dock")
    private val confirmKey = booleanPreferencesKey("confirm_handoff")
    private val rateKey = floatPreferencesKey("tts_rate")
    private val pitchKey = floatPreferencesKey("tts_pitch")
    private val voiceIdKey = stringPreferencesKey("tts_voice_id")
    private val instructionsKey = stringPreferencesKey("custom_rules")
    private val aiProviderKey = stringPreferencesKey("ai_provider")
    private val openAiApiKey = stringPreferencesKey("openai_api_key")
    private val openAiModelKey = stringPreferencesKey("openai_model")
    private val anthropicApiKey = stringPreferencesKey("anthropic_api_key")
    private val anthropicModelKey = stringPreferencesKey("anthropic_model")
    private val openRouterApiKey = stringPreferencesKey("openrouter_api_key")
    private val openRouterModelKey = stringPreferencesKey("openrouter_model")
    private val customBaseUrlKey = stringPreferencesKey("custom_base_url")
    private val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed")

    val settingsFlow: Flow<VoiceSettings> = context.noraPrefs.data.map { p ->
        val rawProvider = p[aiProviderKey].orEmpty()
        val provider = enumValues<AiProvider>().firstOrNull { it.name == rawProvider } ?: AiProvider.GEMINI
        VoiceSettings(
            voiceOutputEnabled = p[voiceOutputKey] ?: true,
            continuousListening = p[handsFreeKey] ?: true,
            autoPipWhenRunning = p[autoPipKey] ?: true,
            dockInCornerWhenActive = p[cornerDockKey] ?: false,
            confirmBeforeHandoff = p[confirmKey] ?: false,
            speechRate = (p[rateKey] ?: 1.02f).coerceIn(0.6f, 1.8f),
            speechPitch = (p[pitchKey] ?: 1.0f).coerceIn(0.6f, 1.5f),
            selectedVoiceId = p[voiceIdKey].orEmpty(),
            customInstructions = p[instructionsKey].orEmpty(),
            aiProvider = provider,
            openAiApiKey = p[openAiApiKey].orEmpty(),
            openAiModel = p[openAiModelKey].orEmpty().ifBlank { AiProvider.OPENAI.defaultModel },
            anthropicApiKey = p[anthropicApiKey].orEmpty(),
            anthropicModel = p[anthropicModelKey].orEmpty().ifBlank { AiProvider.ANTHROPIC.defaultModel },
            openRouterApiKey = p[openRouterApiKey].orEmpty(),
            openRouterModel = p[openRouterModelKey].orEmpty().ifBlank { AiProvider.OPENROUTER.defaultModel },
            customBaseUrl = p[customBaseUrlKey].orEmpty().ifBlank { "https://openrouter.ai/api/v1" },
            onboardingCompleted = p[onboardingCompletedKey] ?: false
        )
    }

    suspend fun setVoiceOutputEnabled(value: Boolean) {
        context.noraPrefs.edit { it[voiceOutputKey] = value }
    }

    suspend fun setContinuousListening(value: Boolean) {
        context.noraPrefs.edit { it[handsFreeKey] = value }
    }

    suspend fun setAutoPipWhenRunning(value: Boolean) {
        context.noraPrefs.edit { it[autoPipKey] = value }
    }

    suspend fun setDockInCornerWhenActive(value: Boolean) {
        context.noraPrefs.edit { it[cornerDockKey] = value }
    }

    suspend fun setConfirmBeforeHandoff(value: Boolean) {
        context.noraPrefs.edit { it[confirmKey] = value }
    }

    suspend fun setSpeechRate(value: Float) {
        context.noraPrefs.edit { it[rateKey] = value.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setSpeechPitch(value: Float) {
        context.noraPrefs.edit { it[pitchKey] = value.coerceIn(0.6f, 1.5f) }
    }

    suspend fun setSelectedVoiceId(value: String) {
        context.noraPrefs.edit { it[voiceIdKey] = value }
    }

    suspend fun setCustomInstructions(value: String) {
        context.noraPrefs.edit { it[instructionsKey] = value }
    }

    suspend fun setAiProvider(provider: AiProvider) {
        context.noraPrefs.edit { it[aiProviderKey] = provider.name }
    }

    suspend fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String = ""
    ) {
        context.noraPrefs.edit { prefs ->
            prefs[aiProviderKey] = provider.name
            when (provider) {
                AiProvider.GEMINI -> Unit
                AiProvider.OPENAI -> {
                    prefs[openAiApiKey] = apiKey.trim()
                    prefs[openAiModelKey] = model.trim().ifBlank { AiProvider.OPENAI.defaultModel }
                }
                AiProvider.ANTHROPIC -> {
                    prefs[anthropicApiKey] = apiKey.trim()
                    prefs[anthropicModelKey] = model.trim().ifBlank { AiProvider.ANTHROPIC.defaultModel }
                }
                AiProvider.OPENROUTER -> {
                    prefs[openRouterApiKey] = apiKey.trim()
                    prefs[openRouterModelKey] = model.trim().ifBlank { AiProvider.OPENROUTER.defaultModel }
                    if (customBaseUrl.isNotBlank()) {
                        prefs[customBaseUrlKey] = customBaseUrl.trim().trimEnd('/')
                    }
                }
            }
        }
    }

    suspend fun setOnboardingCompleted(value: Boolean) {
        context.noraPrefs.edit { it[onboardingCompletedKey] = value }
    }
}
