package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val OmniDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = HudPanelElevated,
    onPrimaryContainer = IceCyan,
    secondary = NeonAzure,
    onSecondary = TextPrimary,
    secondaryContainer = DeepSpaceSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusGranted,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = DeepSpaceSurface,
    onSurface = TextPrimary,
    surfaceVariant = HudPanelElevated,
    onSurfaceVariant = TextSecondary,
    outline = HudPanelBorder,
    error = StatusAlert,
    onError = TextPrimary,
)

private val OmniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun OmniTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = OmniDarkColorScheme,
        typography = OmniTypography,
        shapes = OmniShapes,
        content = content,
    )
}
