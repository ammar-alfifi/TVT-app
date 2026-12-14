package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * Poster loader resolving a TMDB `poster_path` against the `w342` bucket, unless the title has a
 * custom poster override (then that image is drawn everywhere the title appears).
 * @param path the TMDB `poster_path` value ("/xyz.jpg").
 */
@Composable
fun CoilAsyncPoster(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    mediaType: String? = null,
    mediaId: Long? = null,
    size: String = TmdbImages.POSTER_SIZE,
    ignoreCustomOverride: Boolean = false,
    onError: (() -> Unit)? = null,
) {
    val resolvedUrl = rememberPosterUrl(
        mediaType = mediaType,
        mediaId = mediaId,
        posterPath = path,
        size = size,
    )
    TvRemoteImage(
        url = posterDisplayUrl(
            resolvedUrl = resolvedUrl,
            tmdbPosterUrl = TmdbImages.poster(path, size),
            ignoreCustomOverride = ignoreCustomOverride,
        ),
        contentDescription = contentDescription,
        modifier = modifier,
        onError = onError,
    )
}

/**
 * The URL a poster surface loads: the resolved override normally, or the TMDB poster
 * directly once the caller has tapped out the custom image as failed (so a broken
 * custom image falls through to valid TMDB art instead of retrying the same URL).
 * Extracted pure so the fallback path is unit-testable off-device.
 */
internal fun posterDisplayUrl(
    resolvedUrl: String?,
    tmdbPosterUrl: String?,
    ignoreCustomOverride: Boolean,
): String? = if (ignoreCustomOverride) tmdbPosterUrl else resolvedUrl
