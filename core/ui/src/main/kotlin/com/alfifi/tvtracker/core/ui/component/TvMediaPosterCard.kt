package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.theme.BaseTheme

/**
 * 2:3 poster card (M3 `elevated` semantics) that navigates to the details screen.
 * Used across browse/library/detail grids. [onLongClick] opens the quick
 * "add to list" sheet on browse grids.
 *
 * The rating badge shows the IMDb score when known, and nothing at all when it is not — every
 * community statistic in the app is IMDb-sourced (MODIFICATIONS §1).
 */
@Suppress("MagicNumber") // internal rating formatting threshold
@Composable
fun TvMediaPosterCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /** The explore feed shows titles, not scores — the badge is opt-out there. */
    showRating: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val poster = media.posterPath
            PosterWithFallback(
                title = media.title,
                posterPath = poster,
                backdropPath = media.backdropPath,
                modifier = Modifier.fillMaxSize(),
                mediaType = media.mediaType,
                mediaId = media.mediaId,
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    brush = Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                    ),
                ),
            )
            if (showRating) {
                RatingBadgeFor(
                    media = media,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                )
            }
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** The IMDb badge when known; no badge at all when it is not. */
@Composable
private fun RatingBadgeFor(media: MediaSummary, modifier: Modifier = Modifier) {
    media.imdbRating?.takeIf { it > UNRATED }?.let { imdb ->
        TvRatingPill(
            rating = imdb,
            emphasized = true,
            modifier = modifier,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TvMediaPosterCardPreview() {
    BaseTheme(darkTheme = false) {
        TvMediaPosterCard(
            media = MediaSummary(
                mediaId = 1,
                mediaType = "movie",
                title = "سبايدر-مان: يوم جديد",
                originalTitle = "Spider-Man: Brand New Day",
                posterPath = null,
                backdropPath = null,
                overview = null,
                imdbRating = 7.8,
                releaseDate = "2026-07-31",
            ),
            onClick = {},
        )
    }
}

/** A stored score of zero means the title is not rated yet (unreleased), not a real score. */
private const val UNRATED = 0.0
