package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * The current custom-poster map, provided once at the app root.
 *
 * Keeping it in a composition local means every card can resolve its own override without each
 * feature collecting the store or the media row carrying an extra "custom URL" field. A single
 * root-level provider is the intended exception to the implicit-dependency rule: the alternative
 * is threading the map through every card and row in four features.
 */
@Suppress("CompositionLocalAllowlist")
val LocalPosterOverrides = compositionLocalOf<Map<String, String>> { emptyMap() }

/** The custom image for a title, or null when it still uses its TMDB artwork. */
@Composable
fun currentCustomPosterUrl(mediaType: String?, mediaId: Long?): String? {
    val overrides = LocalPosterOverrides.current
    return remember(overrides, mediaType, mediaId) {
        customPosterUrl(overrides, mediaType, mediaId)
    }
}

/** Resolves what a poster surface should load: the custom image first, then the TMDB [posterPath]. */
@Composable
fun rememberPosterUrl(
    mediaType: String?,
    mediaId: Long?,
    posterPath: String?,
    size: String = TmdbImages.POSTER_SIZE,
): String? {
    val overrides = LocalPosterOverrides.current
    return remember(overrides, mediaType, mediaId, posterPath, size) {
        resolvePosterUrl(
            mediaType = mediaType,
            mediaId = mediaId,
            posterPath = posterPath,
            overrides = overrides,
            size = size,
        )
    }
}

/** Pure resolution used by the composable and by unit tests. */
fun resolvePosterUrl(
    mediaType: String?,
    mediaId: Long?,
    posterPath: String?,
    overrides: Map<String, String>,
    size: String = TmdbImages.POSTER_SIZE,
): String? =
    customPosterUrl(overrides, mediaType, mediaId) ?: TmdbImages.poster(posterPath, size)

/** The custom override for a title, or null when it has none (or only a blank one). */
private fun customPosterUrl(
    overrides: Map<String, String>,
    mediaType: String?,
    mediaId: Long?,
): String? {
    if (mediaType == null || mediaId == null) return null
    return overrides[customPosterKey(mediaType, mediaId)]?.takeIf { it.isNotBlank() }
}
