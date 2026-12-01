package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * The art behind a card that carries a personal rating or a review: the frame that identifies the
 * work (an episode still, a title backdrop), veiled by [artScrim] so the text on top keeps its
 * contrast.
 *
 * This is the one implementation of the app's art-backed card. A screen that surfaces a rating or
 * a review should put this behind its content rather than inventing a scrim of its own: the veil is
 * dense at the logical end of the card, where the score and the menu sit, and light at its start,
 * where the art should still read as art. See `docs/DESIGN_SYSTEM.md`.
 */
@Composable
fun BoxScope.ArtBackdrop(
    path: String?,
    modifier: Modifier = Modifier,
    url: (String) -> String? = TmdbImages::still,
) {
    val art = path?.takeIf { it.isNotBlank() } ?: return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier = modifier.matchParentSize()) {
        TvRemoteImage(
            url = if (isDirectImage(art)) art else url(art),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
        )
        Box(modifier = Modifier.matchParentSize().background(artScrim(rtl)))
    }
}

/**
 * The veil: opaque where the score rail sits, and still a veil at the other edge.
 *
 * The light stop was 0.55, which left the artwork bright enough to read as a half-loaded image
 * behind the title instead of as a deliberate surface; 0.72 keeps the art legible as art and the
 * row's text on a ground that is obviously a ground. See `docs/DESIGN_SYSTEM.md`.
 */
@Composable
private fun artScrim(rtl: Boolean): Brush {
    val veil = MaterialTheme.colorScheme.surface
    return remember(rtl, veil) {
        val stops = if (rtl) {
            arrayOf(0f to 0.95f, 0.45f to 0.86f, 1f to ART_VEIL_START)
        } else {
            arrayOf(0f to ART_VEIL_START, 0.55f to 0.86f, 1f to 0.95f)
        }
        Brush.horizontalGradient(*stops.map { (at, alpha) -> at to veil.copy(alpha = alpha) }.toTypedArray())
    }
}

/** True when the stored path is already a loadable URL rather than a TMDB `poster_path`. */
private fun isDirectImage(path: String): Boolean =
    path.startsWith("file://") ||
        path.startsWith("content://") ||
        path.startsWith("data:") ||
        path.startsWith("http://") ||
        path.startsWith("https://")

/**
 * The palette's own veil at the art edge: how much of the surface colour sits over the art where the
 * text begins. `docs/DESIGN_SYSTEM.md` owns the number.
 */
private const val ART_VEIL_START = 0.72f
