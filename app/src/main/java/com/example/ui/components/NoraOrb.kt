package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.NoraPhase
import com.example.ui.theme.AquaTeal
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.ConfirmEmerald
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalRose
import com.example.ui.theme.ThinkingAmber
import kotlin.math.sin

@Composable
fun NoraOrb(
    phase: NoraPhase,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
    onClick: (() -> Unit)? = null,
    contentDescriptionText: String = "Zeno voice avatar"
) {
    val infinite = rememberInfiniteTransition(label = "zeno_avatar_motion")

    val breathe by infinite.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    NoraPhase.SPEAKING -> 620
                    NoraPhase.LISTENING -> 850
                    NoraPhase.THINKING -> 1050
                    NoraPhase.EXECUTING -> 760
                    else -> 2600
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.7f),
        label = "audio_level"
    )

    val primaryGlow by animateColorAsState(
        targetValue = when (phase) {
            NoraPhase.LISTENING -> IceCyan
            NoraPhase.THINKING -> ThinkingAmber
            NoraPhase.EXECUTING -> ConfirmEmerald
            NoraPhase.SPEAKING -> AquaTeal
            NoraPhase.ERROR -> SignalRose
            NoraPhase.IDLE -> IceCyan.copy(alpha = 0.85f)
        },
        animationSpec = tween(320),
        label = "primary_glow"
    )

    val secondaryGlow by animateColorAsState(
        targetValue = when (phase) {
            NoraPhase.LISTENING -> AuroraIndigo
            NoraPhase.THINKING -> IceCyan
            NoraPhase.EXECUTING -> IceCyan
            NoraPhase.SPEAKING -> AuroraIndigo
            NoraPhase.ERROR -> ThinkingAmber
            NoraPhase.IDLE -> AuroraIndigo.copy(alpha = 0.75f)
        },
        animationSpec = tween(320),
        label = "secondary_glow"
    )

    val avatarScale = breathe + (smoothLevel * 0.06f)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_zeno_avatar_poster)
    } else null

    val clickableModifier = if (onClick != null) {
        Modifier
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryGlow),
                onClick = onClick
            )
    } else Modifier

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText }
            .then(clickableModifier)
    ) {
        // Static glowing halo & ring reacting smoothly to state and voice level (no rotation)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerRadius = minDim / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.30f + smoothLevel * 0.18f),
                        secondaryGlow.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerRadius
                ),
                radius = outerRadius,
                center = center
            )

            val ringRadius = outerRadius * (0.85f + smoothLevel * 0.04f)
            val ringStroke = (minDim * 0.018f).coerceAtLeast(2.dp.toPx())
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.92f),
                        secondaryGlow.copy(alpha = 0.78f),
                        primaryGlow.copy(alpha = 0.6f)
                    )
                ),
                radius = ringRadius,
                center = center,
                style = Stroke(width = ringStroke)
            )
        }

        // Front-facing static 3D avatar portrait
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.74f)
                .scale(avatarScale)
                .clip(CircleShape)
                .background(ObsidianVoid)
        ) {
            AsyncImage(
                model = R.drawable.img_zeno_avatar_poster,
                contentDescription = null,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = this.size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to ObsidianVoid.copy(alpha = 0.65f),
                        center = Offset(this.size.width / 2f, this.size.height / 2f),
                        radius = radius
                    ),
                    radius = radius
                )
            }
        }

        // Subtle live equalizer bars near bottom rim when active
        if (phase != NoraPhase.IDLE) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(width = size * 0.34f, height = size * 0.14f)
            ) {
                val barCount = 5
                val totalW = this.size.width
                val barW = totalW / (barCount * 2.2f)
                val gap = (totalW - barCount * barW) / (barCount - 1)
                val baseY = this.size.height * 0.65f
                val maxH = this.size.height * 0.78f

                for (i in 0 until barCount) {
                    val phaseOffset = i * 0.85f
                    val baseAmp = when (phase) {
                        NoraPhase.LISTENING -> 0.35f + smoothLevel * 0.65f
                        NoraPhase.SPEAKING -> 0.72f
                        NoraPhase.THINKING -> 0.42f
                        NoraPhase.EXECUTING -> 0.55f
                        NoraPhase.ERROR -> 0.2f
                        NoraPhase.IDLE -> 0.1f
                    }
                    val wave = ((sin((wavePhase + phaseOffset).toDouble()) + 1.0) / 2.0).toFloat()
                    val h = (maxH * baseAmp * (0.35f + 0.65f * wave)).coerceAtLeast(barW)
                    val x = i * (barW + gap) + barW / 2f
                    drawLine(
                        color = if (phase == NoraPhase.ERROR) SignalRose else primaryGlow,
                        start = Offset(x, baseY - h / 2f),
                        end = Offset(x, baseY + h / 2f),
                        strokeWidth = barW,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
