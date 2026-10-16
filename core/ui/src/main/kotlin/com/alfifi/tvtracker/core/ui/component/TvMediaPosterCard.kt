package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import java.util.Locale

/**
 * 2:3 poster card (M3 `elevated` semantics) that navigates to the details screen.
 * Used across browse/library/detail grids per BUILD_PLAN §6.4. [onLongClick] opens the quick
 * "add to list" sheet on browse grids.
 *
 * The rating badge shows the IMDb score when known, otherwise the TMDB score — and always names the
 * source so the two are never confused (MODIFICATIONS §1).
 */
@Suppress("MagicNumber") // internal rating formatting threshold
@Composable
fun TvMediaPosterCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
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
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    brush = Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                    ),
                ),
            )
            RatingBadgeFor(
                media = media,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            )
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

/** IMDb first, TMDB (source-labelled) as the distinguished fallback. */
@Composable
private fun RatingBadgeFor(media: MediaSummary, modifier: Modifier = Modifier) {
    val imdb = media.imdbRating
    when {
        imdb != null -> RatingBadge(
            rating = imdb,
            label = stringResource(R.string.rating_label_imdb),
            emphasized = true,
            contentDescription = stringResource(R.string.rating_source_imdb),
            modifier = modifier,
        )

        else -> media.voteAverage?.takeIf { it > 0.0 }?.let { tmdb ->
            RatingBadge(
                rating = tmdb,
                label = stringResource(R.string.rating_label_tmdb),
                emphasized = false,
                contentDescription = stringResource(R.string.rating_source_tmdb),
                modifier = modifier,
            )
        }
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
                voteAverage = 7.8,
                releaseDate = "2026-07-31",
            ),
            onClick = {},
        )
    }
}

@Composable
private fun RatingBadge(
    rating: Double,
    label: String,
    emphasized: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (emphasized) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = String.format(Locale.US, "%.1f", rating),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
