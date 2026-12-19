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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Poster card used by every library grid. Unlike [TvMediaPosterCard] it surfaces the *user's* own
 * rating instead of the TMDB score.
 *
 * Status dots (watched / liked / watchlist) were removed: every grid that uses this card is already
 * a status tab, so a bookmark or check on each poster repeated the tab and covered the artwork.
 */
@Composable
fun TvLibraryCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
) {
    // One merged semantics unit (poster, rating badge and title as a single TalkBack stop), with
    // the poster art itself cleared so its title description does not repeat the title text.
    // The root is clipped to the poster shape so the ripple is bounded by it; as with the poster
    // card that also clips the title area to the 12dp radius at the bottom corners.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {}
            .clickable(onClick = onClick),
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
            // The unified fallback chain (custom poster -> poster -> backdrop -> placeholder):
            // a dead poster path must not leave a grey box when the backdrop would have loaded.
            PosterWithFallback(
                title = entry.title,
                posterPath = entry.posterPath,
                backdropPath = entry.backdropPath,
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                mediaType = entry.mediaType,
                mediaId = entry.mediaId,
            )
            val rating = entry.userRating
            if (rating != null && rating > 0.0) {
                RatingBadge(
                    rating = rating,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
            }
            if (onShare != null) {
                LibraryCardShareButton(
                    onShare = onShare,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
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

/** The grid card's share affordance, only composed for a rating-bearing entry. */
@Composable
private fun LibraryCardShareButton(
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onShare,
        modifier = modifier.padding(2.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(R.string.card_share_rating),
                modifier = Modifier
                    .padding(TvSpacing.xxs)
                    .size(18.dp),
            )
        }
    }
}

@Composable
private fun RatingBadge(rating: Double, modifier: Modifier = Modifier) {
    val score = RatingFormat.oneDecimal(rating)
    val description = stringResource(R.string.card_rating_desc, score)
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier.semantics { contentDescription = description },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = TvSpacing.xs, vertical = 2.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = score,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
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
