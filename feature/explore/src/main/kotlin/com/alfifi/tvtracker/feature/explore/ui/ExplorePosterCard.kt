package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.currentCustomPosterUrl
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * The vertical poster card used by the explore rows.
 *
 * A poster, the title and the release year — nothing else. No score is drawn here on purpose: the
 * explore feed is a shelf of covers, and the owner does not want a rating on it at all (the rating
 * lives on the details screen).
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
        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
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
                // Two lines with an ellipsis: a clipped last line lost the end of the sentence
                // («…بتقييم مرتفع» was cut to «…بتقييم»).
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Width of one poster in a horizontal row — the same density Trakt uses on its discover rows. */
private val POSTER_WIDTH = 124.dp
private val CARD_GAP = TvSpacing.xxs + 2.dp
private const val YEAR_LENGTH = 4
