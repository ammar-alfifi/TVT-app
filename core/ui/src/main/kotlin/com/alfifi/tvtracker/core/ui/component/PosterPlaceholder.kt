package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.absoluteValue

/**
 * Designed poster fallback: a deterministic gradient derived from the title plus its first letter
 * (MODIFICATIONS §4.5). Used by every poster surface when both poster and backdrop are missing.
 */
@Composable
fun PosterPlaceholder(title: String, modifier: Modifier = Modifier) {
    val base = rememberPlaceholderColor(title)
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(base, base.copy(alpha = 0.55f), MaterialTheme.colorScheme.surfaceVariant),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title.firstOrNull()?.toString() ?: "?",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
        )
    }
}

/** Stable hue per title so the same title always gets the same placeholder identity. */
@Composable
private fun rememberPlaceholderColor(title: String): Color {
    val hue = (title.hashCode().absoluteValue % 360).toFloat()
    return Color.hsl(hue = hue, saturation = 0.35f, lightness = 0.35f)
}

/** Poster → dimmed backdrop → designed placeholder (the unified fallback chain). */
@Composable
fun PosterWithFallback(
    title: String,
    posterPath: String?,
    backdropPath: String?,
    modifier: Modifier = Modifier,
    mediaType: String? = null,
    mediaId: Long? = null,
) {
    val customPoster = currentCustomPosterUrl(mediaType, mediaId)
    when {
        customPoster != null -> TvRemoteImage(
            url = customPoster,
            contentDescription = title,
            modifier = modifier,
        )

        !posterPath.isNullOrBlank() -> CoilAsyncPoster(
            path = posterPath,
            contentDescription = title,
            modifier = modifier,
            mediaType = mediaType,
            mediaId = mediaId,
        )

        !backdropPath.isNullOrBlank() -> Box(modifier = modifier) {
            CoilAsyncPoster(
                path = backdropPath,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(8.dp),
            )
        }

        else -> PosterPlaceholder(title = title, modifier = modifier)
    }
}
