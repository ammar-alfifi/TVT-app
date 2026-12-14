package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * The current custom-poster overrides, provided once at the app root.
 *
 * This is deliberately ONE stable [SnapshotStateMap] instance for the whole composition, never a
 * fresh `Map` per emission: readers below look up only their own key through a per-key
 * `derivedStateOf`, so a change to title A's override recomposes only cards showing A instead
 * of every poster card in every feature (the previous plain-`Map` local made a new map identity
 * on every write, invalidating all readers at once; and a bare snapshot-map read subscribes to
 * the whole map state, so the derived filter is what actually isolates one key's readers). The
 * root provider mutates this instance in place (assign new entries, remove stale keys); it must
 * never swap in a different instance.
 *
 * Keeping it in a composition local means every card can resolve its own override without each
 * feature collecting the store or the media row carrying an extra "custom URL" field. A single
 * root-level provider is the intended exception to the implicit-dependency rule: the alternative
 * is threading the map through every card and row in four features.
 */
@Suppress("CompositionLocalAllowlist")
val LocalPosterOverrides =
    compositionLocalOf<SnapshotStateMap<String, String>> { mutableStateMapOf() }

/** The custom image for a title, or null when it still uses its TMDB artwork. */
@Composable
fun currentCustomPosterUrl(mediaType: String?, mediaId: Long?): String? {
    val overrides = LocalPosterOverrides.current
    // Per-key derived state: the map is a single snapshot state, so any write re-runs this
    // calculation, but the result is compared structurally — a write to another title yields
    // the same value here and does NOT recompose this reader. Only this key's entry changing
    // (appear / change / removal) propagates.
    val customPoster by remember(overrides, mediaType, mediaId) {
        derivedStateOf { overrides.customPosterUrl(mediaType, mediaId) }
    }
    return customPoster
}

/** Resolves what a poster surface should load: the custom image first, then the TMDB [posterPath]. */
@Composable
fun rememberPosterUrl(
    mediaType: String?,
    mediaId: Long?,
    posterPath: String?,
    size: String = TmdbImages.POSTER_SIZE,
): String? {
    // Resolve this title's entry through the per-key derived state above, so a change to it (and
    // only it) recomposes this surface; the entry value — not the whole map — is the remember
    // key, so resolution re-runs exactly when this title's override appears, changes, or is removed.
    val customPoster = currentCustomPosterUrl(mediaType, mediaId)
    return remember(customPoster, posterPath, size) {
        customPoster ?: TmdbImages.poster(posterPath, size)
    }
}

/**
 * This title's custom override, or null when it has none (or only a blank one).
 *
 * Called inside the per-key `derivedStateOf` in [currentCustomPosterUrl]: the `this[key]`
 * snapshot read subscribes that derived state to the shared [LocalPosterOverrides] map, and the
 * derived state's structural-equality filter keeps unrelated keys' writes from recomposing
 * this title's readers.
 */
private fun SnapshotStateMap<String, String>.customPosterUrl(
    mediaType: String?,
    mediaId: Long?,
): String? {
    if (mediaType == null || mediaId == null) return null
    return this[customPosterKey(mediaType, mediaId)]?.takeIf { it.isNotBlank() }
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
