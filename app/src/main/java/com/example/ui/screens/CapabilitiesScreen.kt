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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DeviceTelemetry
import com.example.data.NoraCapabilitiesCatalog
import com.example.data.NoraCapability
import com.example.ui.theme.AquaTeal
import com.example.ui.theme.ConfirmEmerald
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CapabilitiesScreen(
    telemetry: DeviceTelemetry,
    onRefreshTelemetry: () -> Unit,
    onRunCapability: (String) -> Unit,
    onPickScreenshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Device Controls",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "Tap any action to run it through Zeno",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            IconButton(
                onClick = onRefreshTelemetry,
                modifier = Modifier.testTag("refresh_telemetry_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh device status",
                    tint = IceCyan
                )
            }
        }

        // Live telemetry strip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryItem(
                    icon = if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    value = "${telemetry.batteryPercent}%",
                    label = if (telemetry.isCharging) "Charging" else "Battery",
                    tint = if (telemetry.batteryPercent > 20) ConfirmEmerald else IceCyan
                )
                TelemetryItem(
                    icon = Icons.Rounded.Wifi,
                    value = telemetry.networkLabel,
                    label = "Network",
                    tint = IceCyan
                )
                TelemetryItem(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    value = "${telemetry.mediaVolumePercent}%",
                    label = telemetry.ringerModeLabel,
                    tint = AquaTeal
                )
                TelemetryItem(
                    icon = if (telemetry.flashlightOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                    value = if (telemetry.flashlightOn) "On" else "Off",
                    label = "Torch",
                    tint = if (telemetry.flashlightOn) ConfirmEmerald else TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Visual Screen Guide feature tile
        Surface(
            onClick = onPickScreenshot,
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurfaceHigh,
            border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("capabilities_screen_guide_card")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ImageSearch,
                    contentDescription = null,
                    tint = IceCyan,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Annotate & Guide on Screenshot",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Pick any screenshot and Zeno draws numbered callout rings showing where to tap.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(NoraCapabilitiesCatalog, key = { it.id }) { cap ->
                CapabilityRowCard(
                    capability = cap,
                    onClick = { onRunCapability(cap.examplePrompt) }
                )
            }
        }
    }
}

@Composable
private fun TelemetryItem(
    icon: ImageVector,
    value: String,
    label: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
    }
}

@Composable
private fun CapabilityRowCard(
    capability: NoraCapability,
    onClick: () -> Unit
) {
    val icon = when (capability.actionType) {
        "workflow" -> Icons.Rounded.Bolt
        "toggle_flashlight" -> Icons.Rounded.FlashlightOn
        "adjust_volume" -> Icons.AutoMirrored.Rounded.VolumeUp
        "set_timer", "set_alarm" -> Icons.Rounded.Alarm
        "open_settings" -> Icons.Rounded.Settings
        "open_camera" -> Icons.Rounded.CameraAlt
        "open_app" -> Icons.Rounded.Apps
        "media_control" -> Icons.Rounded.MusicNote
        "navigate" -> Icons.Rounded.Navigation
        "web_search" -> Icons.Rounded.Search
        "dial_number" -> Icons.Rounded.Call
        "send_sms" -> Icons.Rounded.Sms
        "add_calendar_event" -> Icons.Rounded.CalendarMonth
        "screen_tap" -> Icons.Rounded.TouchApp
        "screen_scroll" -> Icons.Rounded.SwipeVertical
        "screen_global" -> Icons.Rounded.TouchApp
        "read_screen" -> Icons.Rounded.Visibility
        "enter_pip" -> Icons.Rounded.PictureInPictureAlt
        else -> Icons.Rounded.Bolt
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("capability_${capability.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = IceCyan,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = capability.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = capability.category.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                Text(
                    text = "“${capability.examplePrompt}”",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
