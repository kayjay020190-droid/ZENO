package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NoraDarkColorScheme = darkColorScheme(
    primary = IceCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ObsidianSurfaceHigh,
    onPrimaryContainer = IceCyanBright,
    secondary = AuroraIndigo,
    onSecondary = ObsidianVoid,
    secondaryContainer = ObsidianSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = AquaTeal,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianBase,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianBase,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder.copy(alpha = 0.55f),
    error = SignalRose,
    onError = ObsidianVoid
)

private val NoraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NoraDarkColorScheme,
        typography = Typography,
        shapes = NoraShapes,
        content = content
    )
}
