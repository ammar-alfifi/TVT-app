package com.alfifi.tvtracker.core.ui.component

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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

/**
 * Loads an absolute image URL (e.g. a TMDB `profile_path` resolved by the caller, or any remote
 * asset). A [ShimmerBox] shows while Coil loads and the image paints over it once it arrives; a
 * null or blank [url] falls back to a neutral surface.
 *
 * The request is remembered on the url: building a new [ImageRequest] on every recomposition threw
 * away Coil's own request identity, so a scrolling grid re-asked for artwork it already held. The
 * visual contract is untouched — `crossfade` and the shimmer are still there.
 *
 * [showLoading] off keeps an accessory (a cover's wordmark) silent: nothing is drawn until the
 * image arrives, so it never flashes a placeholder over the art underneath.
 */
@Composable
fun TvRemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showLoading: Boolean = true,
    onError: (() -> Unit)? = null,
) {
    if (url.isNullOrBlank()) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant))
        return
    }
    val context = LocalContext.current
    // Keyed on the url: a recycled LazyList slot already says "settled" for the previous poster, so
    // the new image drew nothing instead of its shimmer until Coil answered.
    var settled by remember(url) { mutableStateOf(false) }
    // Reduced motion: the crossfade is a transition, so it is switched off with the system
    // animator scale rather than animating a grid of posters the user asked to keep still.
    val crossfadeEnabled = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    val request = remember(context, url, crossfadeEnabled) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(crossfadeEnabled)
            .build()
    }
    Box(modifier = modifier) {
        if (!settled && showLoading) {
            ShimmerBox(modifier = Modifier.fillMaxSize())
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            onState = { state ->
                settled = state is AsyncImagePainter.State.Success ||
                    state is AsyncImagePainter.State.Error
                if (state is AsyncImagePainter.State.Error) onError?.invoke()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
