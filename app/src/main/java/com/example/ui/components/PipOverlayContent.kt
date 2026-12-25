package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.NoraPhase
import com.example.data.StepStatus
import com.example.data.WorkflowStep
import com.example.ui.theme.AquaTeal
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.ConfirmEmerald
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalRose
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThinkingAmber
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class PipCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END
}

@Composable
private fun rememberPhaseAccent(phase: NoraPhase): Color {
    val target = when (phase) {
        NoraPhase.LISTENING -> IceCyan
        NoraPhase.THINKING -> ThinkingAmber
        NoraPhase.EXECUTING -> ConfirmEmerald
        NoraPhase.SPEAKING -> AquaTeal
        NoraPhase.ERROR -> SignalRose
        NoraPhase.IDLE -> IceCyan.copy(alpha = 0.72f)
    }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 320),
        label = "pip_phase_accent"
    )
    return animated
}

private fun phaseStatusText(phase: NoraPhase, isRunning: Boolean): String = when (phase) {
    NoraPhase.LISTENING -> "LISTENING"
    NoraPhase.THINKING -> "THINKING"
    NoraPhase.EXECUTING -> "EXECUTING"
    NoraPhase.SPEAKING -> "SPEAKING"
    NoraPhase.ERROR -> "ATTENTION"
    NoraPhase.IDLE -> if (isRunning) "ACTIVE" else "READY"
}

/**
 * Animated multi-bar voice wave visualizer tuned to Nora's active state
 * and real-time microphone RMS audio level.
 */
@Composable
fun VoiceWaveVisualizer(
    phase: NoraPhase,
    audioLevel: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    barCount: Int = 14
) {
    val infinite = rememberInfiniteTransition(label = "voice_wave_visualizer")
    val waveClock by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    NoraPhase.SPEAKING -> 760
                    NoraPhase.LISTENING -> 900
                    NoraPhase.EXECUTING -> 1050
                    NoraPhase.THINKING -> 1350
                    else -> 2600
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_clock"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 300f, dampingRatio = 0.68f),
        label = "wave_rms"
    )

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val midY = height / 2f
        val barWidth = (width / (barCount * 1.9f)).coerceIn(2.dp.toPx(), 5.dp.toPx())
        val gap = if (barCount > 1) (width - barCount * barWidth) / (barCount - 1) else 0f
        val centerIdx = (barCount - 1) / 2f

        for (i in 0 until barCount) {
            val distFromCenter = if (centerIdx > 0f) abs(i - centerIdx) / centerIdx else 0f
            val envelope = 1f - (distFromCenter * 0.58f)

            val energy = when (phase) {
                NoraPhase.LISTENING -> (0.28f + smoothLevel * 0.72f) * envelope
                NoraPhase.SPEAKING -> 0.72f * envelope
                NoraPhase.EXECUTING -> 0.56f * envelope
                NoraPhase.THINKING -> 0.36f * envelope
                NoraPhase.ERROR -> 0.16f
                NoraPhase.IDLE -> 0.14f * envelope
            }

            val phaseOffset = i * 0.55f
            val sine1 = ((sin((waveClock + phaseOffset).toDouble()) + 1.0) * 0.5).toFloat()
            val sine2 = ((sin((waveClock * 1.6f - phaseOffset * 0.7f).toDouble()) + 1.0) * 0.5).toFloat()
            val blended = (sine1 * 0.65f + sine2 * 0.35f)
            val barHeight = (height * energy * (0.28f + 0.72f * blended)).coerceAtLeast(barWidth)

            val x = i * (barWidth + gap) + barWidth / 2f
            val barColor = if (phase == NoraPhase.ERROR) {
                SignalRose
            } else {
                lerpColor(accentColor, AuroraIndigo, distFromCenter * 0.6f)
            }

            drawLine(
                color = barColor.copy(alpha = if (phase == NoraPhase.IDLE) 0.55f else 0.95f),
                start = Offset(x, midY - barHeight / 2f),
                end = Offset(x, midY + barHeight / 2f),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (stop.red - start.red) * t,
        green = start.green + (stop.green - start.green) * t,
        blue = start.blue + (stop.blue - start.blue) * t,
        alpha = start.alpha + (stop.alpha - start.alpha) * t
    )
}

/**
 * Rendered when MainActivity enters native Android system Picture-in-Picture mode.
 * Anchored by the OS in the screen corner with RemoteAction buttons (Listen, Mute, Stop)
 * so Nora remains responsive while users navigate other apps.
 */
@Composable
fun SystemPipContent(
    phase: NoraPhase,
    isRunning: Boolean,
    audioLevel: Float,
    caption: String,
    workflowSteps: List<WorkflowStep>,
    modifier: Modifier = Modifier
) {
    val accent = rememberPhaseAccent(phase)
    val infinite = rememberInfiniteTransition(label = "pip_dot_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (phase == NoraPhase.IDLE) 1800 else 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val completedSteps = workflowSteps.count { it.status == StepStatus.DONE || it.status == StepStatus.SKIPPED }
    val workflowProgress = if (workflowSteps.isNotEmpty()) {
        completedSteps.toFloat() / workflowSteps.size.toFloat()
    } else 0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(ObsidianSurfaceHigh, ObsidianVoid)
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(
                    colors = listOf(accent.copy(alpha = 0.8f), AuroraIndigo.copy(alpha = 0.45f))
                ),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top row: Live orb + state badge + caption
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NoraOrb(
                    phase = phase,
                    audioLevel = audioLevel,
                    size = 56.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            text = "ZENO • ${phaseStatusText(phase, isRunning)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = caption.ifBlank { "Ready when you are" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom area: Live voice wave visualizer + optional multi-step progress
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                VoiceWaveVisualizer(
                    phase = phase,
                    audioLevel = audioLevel,
                    accentColor = accent,
                    barCount = 18,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                )
                if (workflowSteps.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { workflowProgress.coerceIn(0.08f, 1f) },
                        color = accent,
                        trackColor = ObsidianBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

/**
 * Draggable, corner-snapping persistent Picture-in-Picture overlay component.
 * Anchors smoothly to any of the four screen corners, displays Nora's active state
 * and real-time voice waves, and lets users trigger barge-in listening, stop, expand,
 * or pop directly into native Android system PiP over other apps.
 */
@Composable
fun FloatingCornerDock(
    phase: NoraPhase,
    isRunning: Boolean,
    audioLevel: Float,
    caption: String,
    workflowSteps: List<WorkflowStep>,
    onTapOrb: () -> Unit,
    onStop: () -> Unit,
    onExpand: () -> Unit,
    onPopOutToSystemPip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = rememberPhaseAccent(phase)
    val density = LocalDensity.current
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }

    var snappedCorner by remember { mutableStateOf(PipCorner.BOTTOM_END) }
    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }

    val infinite = rememberInfiniteTransition(label = "dock_dot_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (phase == NoraPhase.IDLE) 1800 else 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dock_pulse_alpha"
    )

    val completedSteps = workflowSteps.count { it.status == StepStatus.DONE || it.status == StepStatus.SKIPPED }
    val workflowProgress = if (workflowSteps.isNotEmpty()) {
        completedSteps.toFloat() / workflowSteps.size.toFloat()
    } else 0f

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val parentW = constraints.maxWidth
        val parentH = constraints.maxHeight
        val maxX = (parentW - cardSize.width - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val maxY = (parentH - cardSize.height - edgeMarginPx).coerceAtLeast(edgeMarginPx)

        val anchorOffset = remember(snappedCorner, maxX, maxY, edgeMarginPx) {
            when (snappedCorner) {
                PipCorner.TOP_START -> IntOffset(edgeMarginPx, edgeMarginPx)
                PipCorner.TOP_END -> IntOffset(maxX, edgeMarginPx)
                PipCorner.BOTTOM_START -> IntOffset(edgeMarginPx, maxY)
                PipCorner.BOTTOM_END -> IntOffset(maxX, maxY)
            }
        }

        val animatedAnchor by animateIntOffsetAsState(
            targetValue = anchorOffset,
            animationSpec = spring(
                stiffness = Spring.StiffnessMediumLow,
                dampingRatio = Spring.DampingRatioLowBouncy
            ),
            label = "pip_corner_snap"
        )

        val displayOffset = if (isDragging) {
            IntOffset(
                x = (anchorOffset.x + dragOffsetX.roundToInt()).coerceIn(edgeMarginPx, maxX),
                y = (anchorOffset.y + dragOffsetY.roundToInt()).coerceIn(edgeMarginPx, maxY)
            )
        } else {
            animatedAnchor
        }

        Surface(
            modifier = Modifier
                .offset { displayOffset }
                .onSizeChanged { cardSize = it }
                .pointerInput(maxX, maxY, edgeMarginPx) {
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetX += dragAmount.x
                            dragOffsetY += dragAmount.y
                        },
                        onDragEnd = {
                            val centerX = (anchorOffset.x + dragOffsetX) + (cardSize.width / 2f)
                            val centerY = (anchorOffset.y + dragOffsetY) + (cardSize.height / 2f)
                            val isRight = centerX >= parentW / 2f
                            val isBottom = centerY >= parentH / 2f
                            snappedCorner = when {
                                !isRight && !isBottom -> PipCorner.TOP_START
                                isRight && !isBottom -> PipCorner.TOP_END
                                !isRight && isBottom -> PipCorner.BOTTOM_START
                                else -> PipCorner.BOTTOM_END
                            }
                            isDragging = false
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        },
                        onDragCancel = {
                            isDragging = false
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        }
                    )
                }
                .testTag("floating_corner_dock"),
            shape = RoundedCornerShape(24.dp),
            color = ObsidianBase.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, accent.copy(alpha = if (phase == NoraPhase.IDLE) 0.4f else 0.78f)),
            tonalElevation = 10.dp,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .width(276.dp)
                    .clickable(onClick = onExpand)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NoraOrb(
                        phase = phase,
                        audioLevel = audioLevel,
                        size = 46.dp,
                        onClick = onTapOrb,
                        contentDescriptionText = stringResource(R.string.cd_toggle_mic)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .alpha(pulseAlpha)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = phaseStatusText(phase, isRunning),
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = caption.ifBlank { "Tap mic to speak" },
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onPopOutToSystemPip,
                        modifier = Modifier.testTag("dock_system_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.cd_enter_pip),
                            tint = IceCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Live visualizer waves strip
                VoiceWaveVisualizer(
                    phase = phase,
                    audioLevel = audioLevel,
                    accentColor = accent,
                    barCount = 20,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                )

                if (workflowSteps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { workflowProgress.coerceIn(0.08f, 1f) },
                        color = accent,
                        trackColor = ObsidianBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Quick responsive action row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Drag to any corner",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onTapOrb,
                            modifier = Modifier.testTag("dock_mic_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.cd_toggle_mic),
                                tint = IceCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onStop,
                            modifier = Modifier.testTag("dock_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.action_stop),
                                tint = SignalRose,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onExpand,
                            modifier = Modifier.testTag("dock_expand_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = stringResource(R.string.cd_expand_pip),
                                tint = TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
