package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutGoogleAccount
import com.example.data.AiProvider
import com.example.data.VoiceOption
import com.example.data.VoiceSettings
import com.example.ui.theme.ConfirmEmerald
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalRose
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: VoiceSettings,
    availableVoices: List<VoiceOption>,
    screenControlEnabled: Boolean,
    signedInUserId: String?,
    signedInDisplayName: String,
    signedInEmail: String,
    isProSubscriber: Boolean,
    cloudSyncError: String?,
    onSignedIn: () -> Unit,
    onBeforeSignOut: () -> Unit,
    onSignedOut: () -> Unit,
    onSelectAiProvider: (AiProvider) -> Unit,
    onSaveProviderConfig: (provider: AiProvider, apiKey: String, model: String, baseUrl: String) -> Unit,
    onOpenPlans: () -> Unit,
    onReopenOnboarding: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onVoiceOutputChange: (Boolean) -> Unit,
    onContinuousListenChange: (Boolean) -> Unit,
    onAutoPipChange: (Boolean) -> Unit,
    onDockInCornerChange: (Boolean) -> Unit,
    onConfirmHandoffChange: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: () -> Unit,
    onSaveCustomInstructions: (String) -> Unit,
    onEnterPipNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var rulesDraft by rememberSaveable(settings.customInstructions) {
        mutableStateOf(settings.customInstructions)
    }
    var showDisclosureDialog by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var providerSavedNote by remember { mutableStateOf<String?>(null) }

    val activeProvider = settings.aiProvider
    var keyDraft by rememberSaveable(
        activeProvider,
        settings.openAiApiKey,
        settings.anthropicApiKey,
        settings.openRouterApiKey
    ) {
        mutableStateOf(
            when (activeProvider) {
                AiProvider.GEMINI -> ""
                AiProvider.OPENAI -> settings.openAiApiKey
                AiProvider.ANTHROPIC -> settings.anthropicApiKey
                AiProvider.OPENROUTER -> settings.openRouterApiKey
            }
        )
    }
    var modelDraft by rememberSaveable(
        activeProvider,
        settings.openAiModel,
        settings.anthropicModel,
        settings.openRouterModel
    ) {
        mutableStateOf(
            when (activeProvider) {
                AiProvider.GEMINI -> AiProvider.GEMINI.defaultModel
                AiProvider.OPENAI -> settings.openAiModel
                AiProvider.ANTHROPIC -> settings.anthropicModel
                AiProvider.OPENROUTER -> settings.openRouterModel
            }
        )
    }
    var baseUrlDraft by rememberSaveable(settings.customBaseUrl) {
        mutableStateOf(settings.customBaseUrl)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    if (showDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            containerColor = ObsidianSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.AccessibilityNew,
                    contentDescription = null,
                    tint = IceCyan
                )
            },
            title = { Text(stringResource(R.string.accessibility_disclosure_title)) },
            text = { Text(stringResource(R.string.accessibility_disclosure_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclosureDialog = false
                        onOpenAccessibilitySettings()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IceCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier.testTag("accessibility_disclosure_confirm_button")
                ) {
                    Text(stringResource(R.string.accessibility_disclosure_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisclosureDialog = false },
                    modifier = Modifier.testTag("accessibility_disclosure_cancel_button")
                ) {
                    Text(stringResource(R.string.accessibility_disclosure_cancel), color = TextSecondary)
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Voice & Behavior",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = "Tune Zeno's voice, PiP window behavior, and safety rules",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        // Account, Per-User Cloud Sync & Subscription
        item {
            SettingsCard(title = "Account & Cloud Sync") {
                if (signedInUserId != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = ConfirmEmerald,
                            modifier = Modifier.size(34.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = signedInDisplayName.ifBlank { "Zeno User" },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = signedInEmail.ifBlank { "Cloud workspace connected" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isProSubscriber) ConfirmEmerald.copy(alpha = 0.16f) else ObsidianSurfaceHigh,
                            border = BorderStroke(1.dp, if (isProSubscriber) ConfirmEmerald else ObsidianBorder)
                        ) {
                            Text(
                                text = if (isProSubscriber) "PRO" else "FREE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isProSubscriber) ConfirmEmerald else TextMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenPlans,
                            border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_plans_button")
                        ) {
                            Icon(Icons.Rounded.WorkspacePremium, null, tint = IceCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isProSubscriber) "Manage Plan" else "Upgrade", color = IceCyan)
                        }
                        OutlinedButton(
                            onClick = {
                                signOutGoogleAccount(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onBeforeAuthSignOut = onBeforeSignOut,
                                    onComplete = onSignedOut
                                )
                            },
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_signout_button")
                        ) {
                            Text("Sign Out", color = TextSecondary)
                        }
                    }
                } else {
                    Text(
                        text = "No setup or account required — Zeno works right away on this phone. Sign in with Google only if you want to sync preferences and history across your devices.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            isSigningIn = true
                            authError = null
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onAuthSuccess = {
                                    isSigningIn = false
                                    onSignedIn()
                                },
                                onAuthError = { msg ->
                                    isSigningIn = false
                                    authError = msg
                                },
                                onAuthCancelled = { isSigningIn = false }
                            )
                        },
                        enabled = !isSigningIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IceCyan,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_google_signin_button")
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObsidianVoid, strokeWidth = 2.dp)
                        } else {
                            Text("Sign in with Google")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenPlans,
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_plans_guest_button")
                    ) {
                        Icon(Icons.Rounded.WorkspacePremium, null, tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("View Zeno Plans", color = TextPrimary)
                    }
                }

                authError?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = SignalRose)
                }
                cloudSyncError?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = SignalRose)
                }

                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onReopenOnboarding,
                    modifier = Modifier.testTag("rerun_setup_wizard_button")
                ) {
                    Text("Re-run Setup Wizard", color = TextMuted)
                }
            }
        }

        // AI Provider Selector (Gemini Default + Optional ChatGPT, Claude, OpenRouter)
        item {
            SettingsCard(title = "AI Provider") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProvider.entries.forEach { provider ->
                        val selected = activeProvider == provider
                        Surface(
                            onClick = {
                                providerSavedNote = null
                                onSelectAiProvider(provider)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) IceCyan.copy(alpha = 0.14f) else ObsidianSurfaceHigh,
                            border = BorderStroke(1.dp, if (selected) IceCyan else ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_provider_${provider.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (selected) IceCyan else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(provider.displayName, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                    Text(provider.subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, "Selected", tint = IceCyan, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (activeProvider.requiresApiKey) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text("${activeProvider.displayName} API key (device-only)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IceCyan,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_provider_api_key_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IceCyan,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_provider_model_input")
                    )
                    if (activeProvider == AiProvider.OPENROUTER) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = baseUrlDraft,
                            onValueChange = { baseUrlDraft = it },
                            label = { Text("HTTPS Base URL") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = IceCyan,
                                unfocusedBorderColor = ObsidianBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_provider_base_url_input")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onSaveProviderConfig(activeProvider, keyDraft, modelDraft, baseUrlDraft)
                            providerSavedNote = "Saved only on this device (excluded from cloud sync and backups)."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = IceCyan, contentColor = ObsidianVoid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_save_provider_button")
                    ) {
                        Text("Save Provider Settings")
                    }
                    providerSavedNote?.let {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = ConfirmEmerald)
                    }
                }
            }
        }

        // Screen Touch & Interaction (Accessibility Service)
        item {
            SettingsCard(title = "Screen Control (Touch & Interact)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (screenControlEnabled) "Active across apps" else "Disabled",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (screenControlEnabled) ConfirmEmerald else TextPrimary
                        )
                        Text(
                            text = "Tap buttons, type into fields, scroll, swipe, and navigate Back/Home/Recents by voice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (screenControlEnabled) ConfirmEmerald.copy(alpha = 0.16f) else ObsidianSurfaceHigh,
                        border = BorderStroke(
                            1.dp,
                            if (screenControlEnabled) ConfirmEmerald else ObsidianBorder
                        )
                    ) {
                        Text(
                            text = if (screenControlEnabled) "ON" else "OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (screenControlEnabled) ConfirmEmerald else TextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { showDisclosureDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (screenControlEnabled) ObsidianSurfaceHigh else IceCyan,
                        contentColor = if (screenControlEnabled) IceCyan else ObsidianVoid
                    ),
                    border = if (screenControlEnabled) BorderStroke(1.dp, IceCyan.copy(alpha = 0.45f)) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_accessibility_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (screenControlEnabled) "Manage in Accessibility Settings"
                        else "Enable Screen Control"
                    )
                }
            }
        }

        // PiP & Hands-Free Controls
        item {
            SettingsCard(title = "Picture-in-Picture & Flow") {
                SettingToggleRow(
                    title = "Auto-enter PiP while running",
                    subtitle = "Automatically float Zeno in the corner when switching apps or pressing Home.",
                    checked = settings.autoPipWhenRunning,
                    onCheckedChange = onAutoPipChange,
                    testTag = "toggle_auto_pip"
                )
                SettingToggleRow(
                    title = "In-app corner dock",
                    subtitle = "Keep a compact Zeno pill pinned in the corner while browsing other tabs.",
                    checked = settings.dockInCornerWhenActive,
                    onCheckedChange = onDockInCornerChange,
                    testTag = "toggle_corner_dock"
                )
                SettingToggleRow(
                    title = "Hands-free continuous listening",
                    subtitle = "Re-open the microphone automatically after Zeno finishes speaking.",
                    checked = settings.continuousListening,
                    onCheckedChange = onContinuousListenChange,
                    testTag = "toggle_continuous_listen"
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onEnterPipNow,
                    border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_enter_pip_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = null,
                        tint = IceCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Minimize to PiP Now", color = IceCyan)
                }
            }
        }

        // Voice Tuning
        item {
            SettingsCard(title = "Zeno Voice Synthesis") {
                SettingToggleRow(
                    title = "Speak responses aloud",
                    subtitle = "Turn off for silent visual captions only.",
                    checked = settings.voiceOutputEnabled,
                    onCheckedChange = onVoiceOutputChange,
                    testTag = "toggle_voice_output"
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Speech Rate  ${String.format(Locale.US, "%.2fx", settings.speechRate)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Slider(
                    value = settings.speechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.7f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = IceCyan,
                        activeTrackColor = IceCyan,
                        inactiveTrackColor = ObsidianBorder
                    )
                )
                Text(
                    text = "Voice Pitch  ${String.format(Locale.US, "%.2f", settings.speechPitch)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Slider(
                    value = settings.speechPitch,
                    onValueChange = onSpeechPitchChange,
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = IceCyan,
                        activeTrackColor = IceCyan,
                        inactiveTrackColor = ObsidianBorder
                    )
                )
                Button(
                    onClick = onPreviewVoice,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IceCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Zeno's Voice")
                }

                if (availableVoices.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "AVAILABLE VOICES",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableVoices.take(6).forEach { voice ->
                            val selected = settings.selectedVoiceId == voice.id
                            Surface(
                                onClick = { onSelectVoice(voice.id) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) IceCyan.copy(alpha = 0.14f) else ObsidianSurfaceHigh,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) IceCyan else ObsidianBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("voice_option_${voice.id.take(12)}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = voice.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = voice.localeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = IceCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Oversight & Custom Instructions
        item {
            SettingsCard(title = "Oversight & Custom Instructions") {
                SettingToggleRow(
                    title = "Confirm before app handoffs",
                    subtitle = "Pause and ask approval before launching apps, calls, messages, or links.",
                    checked = settings.confirmBeforeHandoff,
                    onCheckedChange = onConfirmHandoffChange,
                    testTag = "toggle_confirm_handoff"
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = rulesDraft,
                    onValueChange = { rulesDraft = it },
                    label = { Text("Custom rules / memory") },
                    placeholder = {
                        Text(
                            "e.g. Keep replies extra short. Always prefer Spotify for music.",
                            color = TextMuted
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IceCyan,
                        unfocusedBorderColor = ObsidianBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_instructions_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onSaveCustomInstructions(rulesDraft) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianSurfaceHigh,
                        contentColor = IceCyan
                    ),
                    border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_custom_instructions_button")
                ) {
                    Text("Save Instructions")
                }
            }
        }

        // Privacy & Platform Safety note
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ConfirmEmerald.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = ConfirmEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Zeno uses standard Android Intents, hardware volume/torch controls, native Picture-in-Picture, the Photo Picker, and—only if you opt in—Android's Accessibility Service to tap, type, scroll, and navigate on your behalf when requested.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianVoid,
                checkedTrackColor = IceCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianSurfaceHigh
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
