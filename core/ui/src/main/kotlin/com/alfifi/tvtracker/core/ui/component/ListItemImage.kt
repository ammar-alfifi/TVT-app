package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * One image loader for every list row and wide media row: a stored TMDB path goes through
 * the poster helper, while an imported web poster (a local `file://` copy or a raw URL) is
 * handed to the generic loader as-is. A missing poster shows the title placeholder instead
 * of a blank rectangle — never a backdrop squeezed into the poster shape.
 */
@Composable
fun ListItemImage(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    when {
        path.isNullOrBlank() -> Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            PosterPlaceholder(
                title = contentDescription.orEmpty(),
                modifier = Modifier.fillMaxSize(),
            )
        }
        isDirectImagePath(path) -> TvRemoteImage(
            url = path,
            contentDescription = contentDescription,
            modifier = modifier,
        )
        else -> CoilAsyncPoster(
            path = path,
            contentDescription = contentDescription,
            modifier = modifier,
        )
    }
}

/** True when the stored path is already a loadable URL rather than a TMDB `poster_path`. */
private fun isDirectImagePath(path: String): Boolean =
    path.startsWith("file://") ||
        path.startsWith("content://") ||
        path.startsWith("data:") ||
        path.startsWith("http://") ||
        path.startsWith("https://")
