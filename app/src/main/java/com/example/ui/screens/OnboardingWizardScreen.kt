package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.onGoogleSignInClicked
import com.example.data.AiProvider
import com.example.ui.NoraUiState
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

/**
 * Simple 4-step first-run installation & setup wizard designed for clean devices
 * with zero PC dependency.
 */
@Composable
fun OnboardingWizardScreen(
    state: NoraUiState,
    onSignedIn: () -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onSaveProviderConfig: (provider: AiProvider, apiKey: String, model: String, baseUrl: String) -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenPlans: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    var selectedProvider by rememberSaveable(state.settings.aiProvider) {
        mutableStateOf(state.settings.aiProvider)
    }
    var apiKeyDraft by rememberSaveable(selectedProvider) {
        mutableStateOf(
            when (selectedProvider) {
                AiProvider.GEMINI -> ""
                AiProvider.OPENAI -> state.settings.openAiApiKey
                AiProvider.ANTHROPIC -> state.settings.anthropicApiKey
                AiProvider.OPENROUTER -> state.settings.openRouterApiKey
            }
        )
    }
    var modelDraft by rememberSaveable(selectedProvider) {
        mutableStateOf(
            when (selectedProvider) {
                AiProvider.GEMINI -> AiProvider.GEMINI.defaultModel
                AiProvider.OPENAI -> state.settings.openAiModel
                AiProvider.ANTHROPIC -> state.settings.anthropicModel
                AiProvider.OPENROUTER -> state.settings.openRouterModel
            }
        )
    }
    var baseUrlDraft by rememberSaveable(selectedProvider) {
        mutableStateOf(state.settings.customBaseUrl)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.Center),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top step indicator
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ZENO SETUP • ${step + 1} OF 4",
                        style = MaterialTheme.typography.labelSmall,
                        color = IceCyan
                    )
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text("Skip Setup", color = TextMuted)
                    }
                }
                LinearProgressIndicator(
                    progress = { (step + 1) / 4f },
                    color = IceCyan,
                    trackColor = ObsidianSurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            // Step body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                when (step) {
                    0 -> {
                        Image(
                            painter = painterResource(id = R.drawable.img_zeno_avatar_poster),
                            contentDescription = "Zeno avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(144.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "Welcome to Zeno",
                            style = MaterialTheme.typography.headlineLarge,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Your instant voice assistant that opens apps, launches websites, floats in PiP, and works independently on any Android phone.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }

                    1 -> {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = IceCyan,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Optional Account Sync",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Everything works right away on this phone with zero setup. Sign in with Google only if you want your personal preferences and history synced across devices.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        if (state.signedInUserId != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ConfirmEmerald.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ConfirmEmerald.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = ConfirmEmerald)
                                    Column {
                                        Text(
                                            text = "Signed in as ${state.signedInDisplayName.ifBlank { "Zeno User" }}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = state.signedInEmail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        } else {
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
                                        onAuthCancelled = {
                                            isSigningIn = false
                                        }
                                    )
                                },
                                enabled = !isSigningIn,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = IceCyan,
                                    contentColor = ObsidianVoid
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("onboarding_google_signin_button")
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = ObsidianVoid,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("Sign in with Google")
                                }
                            }
                            authError?.let { err ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(err, style = MaterialTheme.typography.bodySmall, color = SignalRose, textAlign = TextAlign.Center)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = { step = 2 },
                                modifier = Modifier.testTag("onboarding_continue_without_account_button")
                            ) {
                                Text("Continue without an account", color = TextMuted)
                            }
                        }
                    }

                    2 -> {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = IceCyan,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Choose Your AI Brain",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Gemini is built-in and ready immediately — no setup or key needed. Optionally switch to ChatGPT, Claude, or OpenRouter with your own key.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiProvider.entries.forEach { provider ->
                                val active = selectedProvider == provider
                                Surface(
                                    onClick = {
                                        selectedProvider = provider
                                        onSelectProvider(provider)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (active) IceCyan.copy(alpha = 0.14f) else ObsidianSurface,
                                    border = BorderStroke(1.dp, if (active) IceCyan else ObsidianBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("onboarding_provider_${provider.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(provider.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                            Text(provider.subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                        }
                                        if (active) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = IceCyan)
                                        }
                                    }
                                }
                            }

                            if (selectedProvider.requiresApiKey) {
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it },
                                    label = { Text("${selectedProvider.displayName} API Key (device-only)") },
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
                                        .testTag("onboarding_api_key_input")
                                )
                                if (selectedProvider == AiProvider.OPENROUTER) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    OutlinedTextField(
                                        value = baseUrlDraft,
                                        onValueChange = { baseUrlDraft = it },
                                        label = { Text("HTTPS Base URL (optional)") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = IceCyan,
                                            unfocusedBorderColor = ObsidianBorder,
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("onboarding_base_url_input")
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = "Almost Ready",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Enable permissions you want right now — you can change them anytime in the Voice tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SetupActionCard(
                                icon = Icons.Rounded.Mic,
                                title = "Microphone (Voice Control)",
                                statusLabel = if (state.hasMicPermission) "Allowed" else "Tap to allow",
                                active = state.hasMicPermission,
                                onClick = onRequestMicPermission,
                                testTag = "onboarding_mic_button"
                            )
                            SetupActionCard(
                                icon = Icons.Rounded.AccessibilityNew,
                                title = "Screen Control (Optional)",
                                statusLabel = if (state.screenControlEnabled) "Active" else "Open settings",
                                active = state.screenControlEnabled,
                                onClick = onOpenAccessibilitySettings,
                                testTag = "onboarding_a11y_button"
                            )
                            SetupActionCard(
                                icon = Icons.Rounded.WorkspacePremium,
                                title = "Zeno Pro Plans (Optional)",
                                statusLabel = if (state.isProSubscriber) "Pro Active" else "View plans",
                                active = state.isProSubscriber,
                                onClick = onOpenPlans,
                                testTag = "onboarding_plans_button"
                            )
                        }
                    }
                }
            }

            // Bottom navigation buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1 },
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("onboarding_back_button")
                    ) {
                        Text("Back", color = TextPrimary)
                    }
                }
                Button(
                    onClick = {
                        if (step == 2 && selectedProvider.requiresApiKey) {
                            onSaveProviderConfig(selectedProvider, apiKeyDraft, modelDraft, baseUrlDraft)
                        }
                        if (step < 3) step += 1 else onFinish()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IceCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("onboarding_next_button")
                ) {
                    Text(if (step < 3) "Continue" else "Launch Zeno")
                }
            }
        }
    }
}

@Composable
private fun SetupActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    statusLabel: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (active) ConfirmEmerald.copy(alpha = 0.12f) else ObsidianSurface,
        border = BorderStroke(1.dp, if (active) ConfirmEmerald.copy(alpha = 0.5f) else ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, null, tint = if (active) ConfirmEmerald else IceCyan, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(statusLabel, style = MaterialTheme.typography.bodySmall, color = if (active) ConfirmEmerald else TextSecondary)
            }
            if (active) {
                Icon(Icons.Rounded.CheckCircle, null, tint = ConfirmEmerald, modifier = Modifier.size(20.dp))
            }
        }
    }
}
