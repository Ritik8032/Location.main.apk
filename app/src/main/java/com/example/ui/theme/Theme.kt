package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StarlightDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = InkOnCyan,
    primaryContainer = NeonCyanDim,
    onPrimaryContainer = InkPrimary,
    secondary = StarlightIndigo,
    onSecondary = InkPrimary,
    secondaryContainer = CardSlateSurface,
    onSecondaryContainer = StarlightViolet,
    tertiary = SignalEmerald,
    onTertiary = InkOnCyan,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = DeepNavySurface,
    onSurface = InkPrimary,
    surfaceVariant = CardSlateSurface,
    onSurfaceVariant = InkSecondary,
    outline = GlassBorderCyan,
    outlineVariant = GlassBorderSubtle,
    error = SignalRose,
    onError = InkOnCyan,
    errorContainer = SignalRoseContainer,
    onErrorContainer = SignalRose
)

val StarlightShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun StarlightTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StarlightDarkColorScheme,
        typography = StarlightTypography,
        shapes = StarlightShapes,
        content = content
    )
}
