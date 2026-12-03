package com.alfifi.tvtracker.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import com.zaki.dynamic.core.adapter.Material3Adapter
import com.zaki.dynamic.core.themes.DefaultMaterial3Themes
import com.zaki.dynamic.core.themes.palettes.OceanBluePalette

/**
 * True when the palette in scope is a dark one.
 *
 * The app resolves its colours from KMPalette, so `isSystemInDarkTheme()` answers the wrong
 * question as soon as the user picks «داكن» while the system is light. Luminance of the resolved
 * background is the one answer that follows every palette and every mode.
 */
@Composable
fun isDarkPalette(): Boolean = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE

private const val DARK_LUMINANCE = 0.5f

/**
 * Static Material 3 theme for previews and isolated components.
 *
 * The app's live theme comes from KMPalette; this helper deliberately uses one of the library's
 * own families so previews exercise the same palette pipeline as the application.
 */
@Composable
fun BaseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val family = remember {
        DefaultMaterial3Themes.getFamilies().firstOrNull {
            it.id.value == OceanBluePalette.FAMILY_ID
        } ?: DefaultMaterial3Themes.getFamilies().first()
    }
    val adapter = remember { Material3Adapter() }

    adapter.MaterialTheme(
        theme = if (darkTheme) family.dark else family.light,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
