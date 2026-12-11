package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.currentCustomPosterUrl
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.R

/**
 * The vertical poster card used by the explore rows.
 *
 * A poster, the title and the release year — nothing else, except the optional «لماذا هذا؟» chip on
 * the rows that can explain themselves. No score is drawn here on purpose: the explore feed is a
 * shelf of covers, and the owner does not want a rating on it at all (the rating lives on the
 * details screen).
 */
@Composable
internal fun ExplorePosterCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /**
     * Drawn as a small «لماذا هذا؟» affordance over the poster when the row can explain itself.
     * Null on the editorial rows: only «مختار لك» carries evidence, and an icon that opens
     * nothing teaches the wrong thing.
     */
    onReasonClick: (() -> Unit)? = null,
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
                .aspectRatio(POSTER_RATIO)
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
            if (onReasonClick != null) {
                ReasonAffordance(
                    onClick = onReasonClick,
                    modifier = Modifier.align(Alignment.TopStart),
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
        val meta = media.releaseDate?.take(YEAR_LENGTH)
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

/**
 * The «لماذا هذا؟» chip.
 *
 * The tap target is Material's 48 dp while the visible circle is small, so the poster stays
 * readable and the target stays reachable — the design system forbids shrinking the target to fit
 * the drawing.
 */
@Composable
private fun ReasonAffordance(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(TvSpacing.xl + TvSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(REASON_CHIP_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = SCRIM_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.recommendation_why),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(REASON_ICON_SIZE),
            )
        }
    }
}

/**
 * Poster geometry shared by the real card and its skeleton placeholder ([ExploreSectionSkeleton]),
 * so the placeholder occupies the exact box the card will — one definition, no drift between them.
 * Width of one poster in a horizontal row — the same density Trakt uses on its discover rows.
 */
internal val POSTER_WIDTH = 124.dp
internal val CARD_GAP = TvSpacing.xxs + 2.dp
internal const val POSTER_RATIO = 2f / 3f

/** 28 dp inside the 48 dp touch target keeps the affordance small without shrinking the target. */
private val REASON_CHIP_SIZE = 28.dp
private val REASON_ICON_SIZE = 18.dp
private const val SCRIM_ALPHA = 0.72f
private const val YEAR_LENGTH = 4
