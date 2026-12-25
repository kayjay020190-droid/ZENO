package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ExecutedAction
import com.example.data.StepStatus
import com.example.data.WorkflowStep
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
fun ExecutedActionBadge(
    action: ExecutedAction,
    modifier: Modifier = Modifier
) {
    val accent = if (action.succeeded) ConfirmEmerald else SignalRose
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (action.succeeded) Icons.Rounded.Bolt else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = action.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (action.detail.isNotBlank()) {
                    Text(
                        text = action.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun WorkflowPlanCard(
    steps: List<WorkflowStep>,
    isPaused: Boolean,
    pendingConfirmStepId: String?,
    onTogglePause: () -> Unit,
    onEmergencyStop: () -> Unit,
    onApproveStep: () -> Unit,
    onSkipStep: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (steps.isEmpty()) return
    val allFinished = steps.all {
        it.status == StepStatus.DONE || it.status == StepStatus.FAILED || it.status == StepStatus.SKIPPED
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, ObsidianBorder)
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
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = IceCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (allFinished) "Plan Complete" else if (isPaused) "Plan Paused" else "Multi-Step Plan",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!allFinished) {
                        IconButton(
                            onClick = onTogglePause,
                            modifier = Modifier.testTag("workflow_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (isPaused) "Resume plan" else "Pause plan",
                                tint = IceCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onEmergencyStop,
                            modifier = Modifier.testTag("workflow_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Stop plan immediately",
                                tint = SignalRose,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("workflow_dismiss_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss plan",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            steps.forEach { step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (step.status) {
                        StepStatus.RUNNING -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = IceCyan
                        )
                        StepStatus.DONE -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Done",
                            tint = ConfirmEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        StepStatus.FAILED -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Failed",
                            tint = SignalRose,
                            modifier = Modifier.size(18.dp)
                        )
                        StepStatus.AWAITING_CONFIRMATION -> Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "Waiting confirmation",
                            tint = ThinkingAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        StepStatus.SKIPPED -> Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Skipped",
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        StepStatus.PENDING -> Icon(
                            imageVector = Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "Pending",
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${step.stepNumber}. ${step.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (step.status == StepStatus.SKIPPED) TextMuted else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (step.resultDetail.isNotBlank()) {
                            Text(
                                text = step.resultDetail,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (step.id == pendingConfirmStepId) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 28.dp, top = 4.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onApproveStep,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IceCyan,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier.testTag("workflow_approve_button")
                        ) {
                            Text("Allow Step")
                        }
                        OutlinedButton(
                            onClick = { onSkipStep(step.id) },
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier.testTag("workflow_skip_button")
                        ) {
                            Text("Skip", color = TextSecondary)
                        }
                    }
                }
            }
            if (!allFinished) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(28.dp))
                    Text(
                        text = "Speak or type anytime to steer or interrupt.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}
