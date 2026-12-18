package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DualDeckDarkColorScheme = darkColorScheme(
    primary = DeckACyan,
    onPrimary = ObsidianBase,
    primaryContainer = DeckACyanContainer,
    onPrimaryContainer = DeckACyan,
    secondary = DeckBAmber,
    onSecondary = ObsidianBase,
    secondaryContainer = DeckBAmberContainer,
    onSecondaryContainer = DeckBAmber,
    tertiary = SignalEmerald,
    onTertiary = ObsidianBase,
    tertiaryContainer = SignalEmeraldContainer,
    onTertiaryContainer = SignalEmerald,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBase,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateElevated,
    surfaceContainerHigh = SlateHigh,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = SignalCrimson,
    onError = ObsidianBase,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimson
)

private val DualDeckShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DualDeckTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DualDeckDarkColorScheme,
        typography = DualDeckTypography,
        shapes = DualDeckShapes,
        content = content
    )
}
