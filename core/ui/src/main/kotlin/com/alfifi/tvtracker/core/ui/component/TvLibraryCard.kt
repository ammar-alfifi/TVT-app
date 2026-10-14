package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import java.util.Locale

/**
 * Poster card used by every library grid. Unlike [TvMediaPosterCard] it surfaces the *user's* own
 * rating and status (watched / liked / watchlist) instead of the TMDB score.
 */
@Composable
fun TvLibraryCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
            val poster = entry.posterPath
            if (poster != null) {
                CoilAsyncPoster(
                    path = poster,
                    contentDescription = entry.title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(8.dp),
                )
            }
            val rating = entry.userRating
            if (rating != null && rating > 0.0) {
                RatingBadge(
                    rating = rating,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
            }
            StatusRow(
                entry = entry,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
            )
        }
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun RatingBadge(rating: Double, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = String.format(Locale.US, "%.1f", rating),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun StatusRow(entry: LibraryEntry, modifier: Modifier = Modifier) {
    val badges: List<Pair<ImageVector, Color>> = buildList {
        if (entry.isWatched) add(Icons.Filled.CheckCircle to MaterialTheme.colorScheme.primary)
        if (entry.isLiked) add(Icons.Filled.Favorite to MaterialTheme.colorScheme.error)
        if (entry.isInWatchlist) add(Icons.Filled.Bookmark to MaterialTheme.colorScheme.tertiary)
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badges.forEach { (icon, tint) ->
            StatusDot(icon = icon, tint = tint)
        }
    }
}

@Composable
private fun StatusDot(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        contentColor = tint,
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.padding(3.dp).size(14.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TvLibraryCardPreview() {
    BaseTheme(darkTheme = false) {
        TvLibraryCard(
            entry = LibraryEntry(
                mediaId = 1,
                mediaType = "movie",
                title = "الخلاص من شاوشانك",
                posterPath = null,
                backdropPath = null,
                userRating = 4.5,
                review = null,
                isLiked = true,
                isInWatchlist = false,
                isWatched = true,
                watchedAt = 0L,
                updatedAt = 0L,
            ),
            onClick = {},
        )
    }
}
