package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MessageSender
import com.example.data.NoraPhase
import com.example.data.QuickPromptChips
import com.example.ui.NoraUiState
import com.example.ui.components.ExecutedActionBadge
import com.example.ui.components.NoraOrb
import com.example.ui.components.ScreenGuideCard
import com.example.ui.components.WorkflowPlanCard
import com.example.ui.theme.AquaTeal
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
import com.example.ui.theme.ThinkingAmber

@Composable
fun NoraHomeScreen(
    state: NoraUiState,
    onRequestMicPermission: () -> Unit,
    onOrbClick: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onEnterPip: () -> Unit,
    onToggleCornerDock: () -> Unit,
    onToggleVoiceOutput: () -> Unit,
    onEmergencyStop: () -> Unit,
    onToggleWorkflowPause: () -> Unit,
    onApproveStep: () -> Unit,
    onSkipStep: (String) -> Unit,
    onDismissWorkflow: () -> Unit,
    onPickScreenshot: () -> Unit,
    onCloseScreenGuide: () -> Unit,
    onSpeakText: (String) -> Unit,
    onAskAboutScreen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by rememberSaveable { mutableStateOf("") }

    val statusColor = when (state.phase) {
        NoraPhase.LISTENING -> IceCyan
        NoraPhase.THINKING -> ThinkingAmber
        NoraPhase.EXECUTING -> ConfirmEmerald
        NoraPhase.SPEAKING -> AquaTeal
        NoraPhase.ERROR -> SignalRose
        NoraPhase.IDLE -> TextMuted
    }
    val statusLabel = when (state.phase) {
        NoraPhase.LISTENING -> "LISTENING"
        NoraPhase.THINKING -> "THINKING"
        NoraPhase.EXECUTING -> "EXECUTING"
        NoraPhase.SPEAKING -> "SPEAKING"
        NoraPhase.ERROR -> "ERROR"
        NoraPhase.IDLE -> if (state.isRunning) "ACTIVE • PiP ARMED" else "STANDBY"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianSurface.copy(alpha = 0.65f),
                        ObsidianVoid,
                        ObsidianVoid
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.Center)
                .padding(horizontal = 16.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPickScreenshot,
                        modifier = Modifier.testTag("screen_guide_pick_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = "Guide me on a screenshot",
                            tint = IceCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleVoiceOutput,
                        modifier = Modifier.testTag("voice_mute_button")
                    ) {
                        Icon(
                            imageVector = if (state.settings.voiceOutputEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = stringResource(R.string.cd_toggle_voice),
                            tint = if (state.settings.voiceOutputEnabled) TextPrimary else TextMuted,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Surface(
                        onClick = onEnterPip,
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianSurfaceHigh,
                        border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("enter_pip_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.cd_enter_pip),
                                tint = IceCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "PiP",
                                style = MaterialTheme.typography.labelLarge,
                                color = IceCyan
                            )
                        }
                    }
                }
            }

            // Main scrollable workspace
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NoraOrb(
                            phase = state.phase,
                            audioLevel = state.audioLevel,
                            size = 188.dp,
                            onClick = {
                                if (!state.hasMicPermission) {
                                    onRequestMicPermission()
                                } else {
                                    onOrbClick()
                                }
                            },
                            contentDescriptionText = stringResource(R.string.cd_nora_orb),
                            modifier = Modifier.testTag("nora_orb_button")
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = state.liveCaption,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (state.phase == NoraPhase.ERROR) SignalRose else TextPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Active mode control strip
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.isRunning || state.phase != NoraPhase.IDLE) {
                                Button(
                                    onClick = onEmergencyStop,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SignalRose.copy(alpha = 0.2f),
                                        contentColor = SignalRose
                                    ),
                                    border = BorderStroke(1.dp, SignalRose.copy(alpha = 0.55f)),
                                    modifier = Modifier.testTag("emergency_stop_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop Now")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        if (!state.hasMicPermission) onRequestMicPermission()
                                        else onOrbClick()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = IceCyan,
                                        contentColor = ObsidianVoid
                                    ),
                                    modifier = Modifier.testTag("start_nora_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Talk to Zeno")
                                }
                            }

                            Surface(
                                onClick = onToggleCornerDock,
                                shape = RoundedCornerShape(24.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, ObsidianBorder),
                                modifier = Modifier.testTag("corner_dock_toggle_button")
                            ) {
                                Text(
                                    text = if (state.settings.dockInCornerWhenActive) "Docked" else "Corner Pill",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }

                // Mic Permission Callout if needed
                if (!state.hasMicPermission) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ObsidianSurface,
                            border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = IceCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.mic_permission_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.mic_permission_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                                Button(
                                    onClick = onRequestMicPermission,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = IceCyan,
                                        contentColor = ObsidianVoid
                                    ),
                                    modifier = Modifier.testTag("grant_mic_button")
                                ) {
                                    Text("Allow")
                                }
                            }
                        }
                    }
                }

                // Screenshot visual guide card
                state.screenGuideBitmap?.let { bmp ->
                    item {
                        ScreenGuideCard(
                            bitmap = bmp,
                            result = state.screenGuideResult,
                            isAnalyzing = state.isAnalyzingScreen,
                            errorMessage = state.screenGuideError,
                            onSpeakStep = onSpeakText,
                            onAskFollowUp = onAskAboutScreen,
                            onClose = onCloseScreenGuide
                        )
                    }
                }

                // Multi-step workflow card
                item {
                    AnimatedVisibility(visible = state.workflowSteps.isNotEmpty()) {
                        WorkflowPlanCard(
                            steps = state.workflowSteps,
                            isPaused = state.isWorkflowPaused,
                            pendingConfirmStepId = state.pendingConfirmStepId,
                            onTogglePause = onToggleWorkflowPause,
                            onEmergencyStop = onEmergencyStop,
                            onApproveStep = onApproveStep,
                            onSkipStep = onSkipStep,
                            onDismiss = onDismissWorkflow
                        )
                    }
                }

                // Quick natural command chips
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "TRY A NATURAL COMMAND",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            items(QuickPromptChips) { chip ->
                                AssistChip(
                                    onClick = { onSubmitCommand(chip) },
                                    label = {
                                        Text(
                                            text = chip,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = IceCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = ObsidianSurface,
                                        labelColor = TextPrimary
                                    ),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.testTag("quick_chip_${chip.take(10).lowercase().replace(" ", "_")}")
                                )
                            }
                        }
                    }
                }

                // Latest 2 conversation exchanges
                val latest = state.messages.takeLast(4)
                items(latest, key = { it.id }) { msg ->
                    val isUser = msg.sender == MessageSender.USER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (isUser) 18.dp else 6.dp,
                                bottomEnd = if (isUser) 6.dp else 18.dp
                            ),
                            color = when {
                                msg.isError -> SignalRose.copy(alpha = 0.14f)
                                isUser -> IceCyan.copy(alpha = 0.16f)
                                else -> ObsidianSurface
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    msg.isError -> SignalRose.copy(alpha = 0.45f)
                                    isUser -> IceCyan.copy(alpha = 0.35f)
                                    else -> ObsidianBorder
                                }
                            ),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (msg.isError) SignalRose else TextPrimary
                                )
                                msg.executedAction?.let { act ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    ExecutedActionBadge(action = act)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom command input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.hint_command_input),
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IceCyan,
                        unfocusedBorderColor = ObsidianBorder,
                        focusedContainerColor = ObsidianSurface,
                        unfocusedContainerColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = IceCyan
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank()) {
                                onSubmitCommand(inputText)
                                inputText = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input")
                )

                Surface(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            onSubmitCommand(inputText)
                            inputText = ""
                        } else if (!state.hasMicPermission) {
                            onRequestMicPermission()
                        } else {
                            onOrbClick()
                        }
                    },
                    shape = CircleShape,
                    color = IceCyan,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("command_send_or_mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (inputText.isNotBlank()) {
                                Icons.AutoMirrored.Rounded.Send
                            } else {
                                Icons.Rounded.Mic
                            },
                            contentDescription = if (inputText.isNotBlank()) {
                                stringResource(R.string.cd_send_command)
                            } else {
                                stringResource(R.string.cd_toggle_mic)
                            },
                            tint = ObsidianVoid,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
