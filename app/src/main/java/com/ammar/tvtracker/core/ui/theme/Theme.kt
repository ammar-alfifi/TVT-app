package com.ammar.tvtracker.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val DarkPrimary = Color(0xFF09090B)
val DarkSecondary = Color(0xFF141416)
val DarkAccent = Color(0xFFFFFFFF)
val DarkAccentText = Color(0xFF000000)
val DarkText = Color(0xFFF2F2F2)
val DarkTextSecondary = Color(0xFF8E8E93)
val DarkBorder = Color(0xFF27272A)

val LightPrimary = Color(0xFFF8F9FA)
val LightSecondary = Color(0xFFFFFFFF)
val LightAccent = Color(0xFF000000)
val LightAccentText = Color(0xFFFFFFFF)
val LightText = Color(0xFF1C1C1E)
val LightTextSecondary = Color(0xFF8E8E93)
val LightBorder = Color(0xFFE5E5EA)

val Danger = Color(0xFFFF453A)
val Success = Color(0xFF32D74B)
val Warning = Color(0xFFFFD60A)

private val DarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkAccentText,
    primaryContainer = DarkAccent.copy(alpha = 0.15f),
    secondary = DarkSecondary,
    onSecondary = DarkText,
    background = DarkPrimary,
    onBackground = DarkText,
    surface = DarkSecondary,
    onSurface = DarkText,
    surfaceVariant = DarkBorder,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    error = Danger,
    onError = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightAccentText,
    primaryContainer = LightAccent.copy(alpha = 0.1f),
    secondary = LightSecondary,
    onSecondary = LightText,
    background = LightPrimary,
    onBackground = LightText,
    surface = LightSecondary,
    onSurface = LightText,
    surfaceVariant = LightBorder,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    error = Danger,
    onError = Color.White,
)

@Composable
fun TVTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content,
    )
}
