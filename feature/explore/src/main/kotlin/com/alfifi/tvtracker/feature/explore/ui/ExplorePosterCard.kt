package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.TvRatingPill
import com.alfifi.tvtracker.core.ui.component.currentCustomPosterUrl

/**
 * The vertical poster card used by the explore rows.
 *
 * Trakt's «Discover» cards carry a poster, the title and a small meta chip; the M3 translation
 * keeps the same information density: the IMDb pill on the poster, the title below it and the
 * release year as the secondary line.
 */
@Composable
internal fun ExplorePosterCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /** Replaces the premiere year when the row is about something else (e.g. "today"). */
    metaLabel: String? = null,
) {
    Column(
        modifier = modifier
            .width(POSTER_WIDTH)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val poster = media.posterPath
            if (!poster.isNullOrBlank() || currentCustomPosterUrl(media.mediaType, media.mediaId) != null) {
                CoilAsyncPoster(
                    path = poster,
                    contentDescription = media.title,
                    modifier = Modifier.fillMaxSize(),
                    mediaType = media.mediaType,
                    mediaId = media.mediaId,
                )
            }
            // The IMDb score is the whole point of a ranked row; without it «الأعلى تقييماً» was a
            // list of posters whose rating the user had to open each title to see.
            media.imdbRating?.takeIf { it > UNRATED }?.let { imdb ->
                TvRatingPill(
                    rating = imdb,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(PILL_INSET),
                )
            }
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = metaLabel ?: media.releaseDate?.take(YEAR_LENGTH)
        if (!meta.isNullOrBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Width of one poster in a horizontal row — the same density Trakt uses on its discover rows. */
private val POSTER_WIDTH = 124.dp
private const val YEAR_LENGTH = 4

/** No IMDb score yet — the pill stays hidden rather than showing «0.0». */
private const val UNRATED = 0.0

private val PILL_INSET = 6.dp
