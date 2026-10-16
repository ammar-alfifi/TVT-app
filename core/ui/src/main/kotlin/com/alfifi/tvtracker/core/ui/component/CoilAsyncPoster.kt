package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.ui.image.TmdbImages

/**
 * Poster loader resolving a TMDB `poster_path` against the `w342` bucket. A [ShimmerBox] shows while
 * Coil loads and the poster paints over it once it arrives.
 * @param path the TMDB `poster_path` value ("/xyz.jpg").
 */
@Composable
fun CoilAsyncPoster(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var settled by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        if (!settled) {
            ShimmerBox(modifier = Modifier.fillMaxSize())
        }
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(TmdbImages.poster(path))
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onState = { state ->
                settled = state is AsyncImagePainter.State.Success ||
                    state is AsyncImagePainter.State.Error
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
