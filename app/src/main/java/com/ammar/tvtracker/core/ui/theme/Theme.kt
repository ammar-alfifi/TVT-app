package com.ammar.tvtracker.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Danger = Color(0xFFE50914)

private val CinematiqueColorScheme = darkColorScheme(
    primary = CinematiqueColors.ActiveAccent,
    onPrimary = CinematiqueColors.CosmicBlack,
    primaryContainer = CinematiqueColors.ActiveAccent.copy(alpha = 0.15f),
    secondary = CinematiqueColors.InteractiveGray,
    onSecondary = CinematiqueColors.ActiveAccent,
    secondaryContainer = CinematiqueColors.SmokedGlass,
    background = CinematiqueColors.CosmicBlack,
    onBackground = CinematiqueColors.ActiveAccent,
    surface = CinematiqueColors.ElevatedSlate,
    onSurface = CinematiqueColors.ActiveAccent,
    surfaceVariant = CinematiqueColors.InteractiveGray,
    onSurfaceVariant = CinematiqueColors.SlateSilver,
    outline = CinematiqueColors.GlassBorder,
    outlineVariant = CinematiqueColors.GlassBorderLight,
    error = Danger,
    onError = CinematiqueColors.ActiveAccent,
    tertiary = CinematiqueColors.SlateSilver,
    onTertiary = CinematiqueColors.ActiveAccent,
    tertiaryContainer = CinematiqueColors.SmokedGlass,
    inverseSurface = CinematiqueColors.ActiveAccent,
    inverseOnSurface = CinematiqueColors.CosmicBlack,
    inversePrimary = CinematiqueColors.CosmicBlack,
    surfaceTint = CinematiqueColors.ActiveAccent,
)

@Composable
fun TVTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CinematiqueColorScheme,
        typography = CinematiqueTypography,
        content = content,
    )
}
