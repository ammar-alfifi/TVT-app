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
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * 2:3 poster card (M3 `elevated` semantics) that navigates to the details screen.
 * Used across browse/library/detail grids. [onLongClick] opens the quick
 * "add to list" sheet on browse grids.
 *
 * A poster and its title, nothing else: no score is drawn on the artwork (the owner does not want
 * a rating badge over a cover anywhere in the app; the score lives on the details screen).
 */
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
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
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
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        // The year, not the score: a rating badge over a cover is the owner's explicit no, and
        // that decision is about the number's place, so the grid still names no score. A year is
        // the least a title needs to be told apart from its sequel.
        val year = media.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
        if (year != null) {
            Text(
                text = year,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

private const val YEAR_LENGTH = 4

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
