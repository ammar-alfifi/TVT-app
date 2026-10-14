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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.theme.BaseTheme

/**
 * 2:3 poster card (M3 `elevated` semantics) that navigates to the details screen.
 * Used across browse/library/detail grids per BUILD_PLAN §6.4. [onLongClick] opens the quick
 * "add to list" sheet on browse grids.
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
            PosterArte(
                title = media.title,
                posterPath = poster,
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
            val rating = media.voteAverage
            if (rating != null && rating > 0.0) {
                RatingBadge(
                    rating = rating,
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
private fun PosterArte(
    title: String,
    posterPath: String?,
    modifier: Modifier = Modifier,
) {
    val poster = posterPath
    if (poster != null) {
        CoilAsyncPoster(
            path = poster,
            contentDescription = title,
            modifier = modifier,
        )
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp),
        )
    }
}

@Composable
private fun RatingBadge(
    rating: Double,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Text(
            text = "%.1f".format(rating),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
