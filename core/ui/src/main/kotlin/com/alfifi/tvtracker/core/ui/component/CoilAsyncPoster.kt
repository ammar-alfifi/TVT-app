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
        url = if (ignoreCustomOverride) TmdbImages.poster(path, size) else resolvedUrl,
        contentDescription = contentDescription,
        modifier = modifier,
        onError = onError,
    )
}
