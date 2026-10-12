package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * Poster loader resolving a TMDB `poster_path` against the `w342` bucket.
 * @param path the TMDB `poster_path` value ("/xyz.jpg").
 */
@Composable
fun CoilAsyncPoster(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(TmdbImages.poster(path))
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}
