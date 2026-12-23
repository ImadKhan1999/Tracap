package com.tracap.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val BrandColors = darkColorScheme(
    primary = CyberMint,
    onPrimary = DeepVoid,
    primaryContainer = BorderDark,
    onPrimaryContainer = CyberMint,
    secondary = SkyDiamond,
    onSecondary = DeepVoid,
    secondaryContainer = BorderDark,
    onSecondaryContainer = CyberMint,
    tertiary = ElectricCobalt,
    background = DeepVoid,
    onBackground = TextPrimary,
    surface = DeepVoid,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = DeepVoid,
    surfaceContainerLow = SurfaceCard,
    surfaceContainer = SlateObsidian,
    surfaceContainerHigh = SurfaceCard,
    surfaceContainerHighest = SurfaceCard,
    outline = TextSecondary,
    outlineVariant = BorderDark,
    error = StatusError,
)

/** ImadLabs apps are dark by design, whatever the system theme is. */
@Composable
fun TracapTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = BrandColors, typography = Typography, content = content)
}
