package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.ScreenGuideResult
import com.example.ui.theme.AuroraIndigo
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
import kotlin.math.hypot

/**
 * Interactive screenshot walkthrough card rendered inside Zeno (Creator-Program compliant).
 * Users can tap any glowing target ring directly on the image, step through callouts,
 * have Zeno read each instruction aloud, and ask follow-up questions about the screen.
 */
@Composable
fun ScreenGuideCard(
    bitmap: Bitmap,
    result: ScreenGuideResult?,
    isAnalyzing: Boolean,
    errorMessage: String?,
    onSpeakStep: (String) -> Unit,
    onAskFollowUp: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val imgAspect = (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f))
        .coerceIn(0.48f, 1.8f)

    var activeIndex by remember(result) { mutableIntStateOf(0) }
    var followUpText by rememberSaveable { mutableStateOf("") }
    val annotations = result?.annotations.orEmpty()
    val safeIndex = activeIndex.coerceIn(0, (annotations.size - 1).coerceAtLeast(0))

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = IceCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Interactive Screen Guide",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("screen_guide_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close screen guide",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(imgAspect)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianVoid)
                    .pointerInput(annotations) {
                        if (annotations.isEmpty()) return@pointerInput
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val nx = offset.x / w
                            val ny = offset.y / h
                            val hitIdx = annotations.indexOfFirst { ann ->
                                hypot(nx - ann.xPercent, ny - ann.yPercent) <= (ann.radiusPercent + 0.08f)
                            }
                            if (hitIdx >= 0) {
                                activeIndex = hitIdx
                                val ann = annotations[hitIdx]
                                onSpeakStep("${ann.label}. ${ann.instruction}")
                            }
                        }
                    }
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Interactive annotated screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                if (annotations.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        annotations.forEachIndexed { idx, ann ->
                            val isSelected = idx == safeIndex
                            val cx = ann.xPercent * size.width
                            val cy = ann.yPercent * size.height
                            val r = ann.radiusPercent * size.minDimension
                            val ringColor = if (isSelected) ConfirmEmerald else IceCyan

                            drawCircle(
                                color = ringColor.copy(alpha = if (isSelected) 0.28f else 0.14f),
                                radius = r * if (isSelected) 1.38f else 1.18f,
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = ringColor,
                                radius = r,
                                center = Offset(cx, cy),
                                style = Stroke(width = (if (isSelected) 4.dp else 2.5.dp).toPx())
                            )
                            drawCircle(
                                color = if (isSelected) ConfirmEmerald else AuroraIndigo,
                                radius = 12.dp.toPx(),
                                center = Offset(cx - r * 0.7f, cy - r * 0.7f)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 12.dp.toPx(),
                                center = Offset(cx - r * 0.7f, cy - r * 0.7f),
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                }

                if (isAnalyzing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianVoid.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = IceCyan)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Mapping screen elements…",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SignalRose
                )
            } else if (result != null) {
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                if (annotations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    // Walkthrough Prev / Speak / Next controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "TAP A RING OR STEP THROUGH (${safeIndex + 1}/${annotations.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (safeIndex > 0) {
                                        activeIndex = safeIndex - 1
                                        val ann = annotations[activeIndex]
                                        onSpeakStep("${ann.label}. ${ann.instruction}")
                                    }
                                },
                                enabled = safeIndex > 0,
                                modifier = Modifier.testTag("guide_prev_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Previous step",
                                    tint = if (safeIndex > 0) IceCyan else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    val ann = annotations[safeIndex]
                                    onSpeakStep("${ann.label}. ${ann.instruction}")
                                },
                                modifier = Modifier.testTag("guide_speak_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Read active step aloud",
                                    tint = ConfirmEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (safeIndex < annotations.lastIndex) {
                                        activeIndex = safeIndex + 1
                                        val ann = annotations[activeIndex]
                                        onSpeakStep("${ann.label}. ${ann.instruction}")
                                    }
                                },
                                enabled = safeIndex < annotations.lastIndex,
                                modifier = Modifier.testTag("guide_next_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Next step",
                                    tint = if (safeIndex < annotations.lastIndex) IceCyan else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        annotations.forEachIndexed { idx, ann ->
                            val selected = idx == safeIndex
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) ConfirmEmerald else ObsidianBorder,
                                animationSpec = tween(200),
                                label = "step_border"
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) ConfirmEmerald.copy(alpha = 0.12f) else ObsidianSurfaceHigh,
                                border = BorderStroke(1.dp, borderColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        activeIndex = idx
                                        onSpeakStep("${ann.label}. ${ann.instruction}")
                                    }
                                    .testTag("guide_step_${ann.stepNumber}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) ConfirmEmerald else IceCyan),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = ann.stepNumber.toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ObsidianVoid
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ann.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = ann.instruction,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Ask a targeted follow-up question on the same screenshot
            if (!isAnalyzing) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = followUpText,
                        onValueChange = { followUpText = it },
                        placeholder = {
                            Text(
                                text = "Ask where to tap on this screen…",
                                color = TextMuted
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IceCyan,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (followUpText.isNotBlank()) {
                                    onAskFollowUp(followUpText.trim())
                                    followUpText = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("guide_followup_input")
                    )
                    Surface(
                        onClick = {
                            if (followUpText.isNotBlank()) {
                                onAskFollowUp(followUpText.trim())
                                followUpText = ""
                            }
                        },
                        shape = CircleShape,
                        color = IceCyan,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("guide_followup_send")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Ask about this screenshot",
                                tint = ObsidianVoid,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
