package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.StarRatingDisplay
import com.alfifi.tvtracker.feature.library.R

/**
 * In-progress series above the library tabs: the answer to "what am I in the middle of?" that a
 * binary watched grid cannot give. It disappears entirely when nothing is being followed, so it
 * costs no vertical space in a finished library.
 *
 * The header folds the rail into one line (the choice survives relaunches), and every card carries
 * its own dismiss button: a show the user will never continue should not sit in the rail forever.
 * A dismissed show returns on its own once another episode is watched.
 */
@Composable
internal fun ContinueWatchingRail(
    shows: List<ContinueWatchingShow>,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onDismissShow: (ContinueWatchingShow) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ContinueWatchingHeader(
            count = shows.size,
            collapsed = collapsed,
            onToggle = onToggle,
        )
        if (!collapsed) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = LibrarySpacing.Screen),
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
            ) {
                items(items = shows, key = { it.mediaId }) { show ->
                    ContinueCard(
                        show = show,
                        onClick = { onMediaClick(show.toSummary()) },
                        onDismiss = { onDismissShow(show) },
                    )
                }
            }
        }
    }
}

/** The fold control: title and count stay visible while folded, so the rail is never lost. */
@Composable
private fun ContinueWatchingHeader(
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    val toggleLabel = stringResource(
        if (collapsed) R.string.library_continue_expand else R.string.library_continue_collapse,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = 2.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onToggle, onClickLabel = toggleLabel, role = Role.Button)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.library_continue_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * One compact card: the poster, the show, the episode it stopped at and the count, on a single
 * 100dp row. The tall poster card cost ~200dp per show and pushed the user's lists off the first
 * screenful; the rail is an entry point, not the page.
 */
@Composable
private fun ContinueCard(
    show: ContinueWatchingShow,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = show.title.ifBlank { stringResource(R.string.library_continue_untitled) }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(CARD_WIDTH)
            .height(CARD_HEIGHT),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(CARD_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            ContinuePoster(show = show, title = title)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ContinueFact(
                    text = stringResource(
                        R.string.library_continue_last,
                        show.lastSeason,
                        show.lastEpisode,
                    ),
                )
                ContinueFact(
                    text = pluralStringResource(
                        R.plurals.library_continue_episodes,
                        show.watchedEpisodes,
                        show.watchedEpisodes,
                    ),
                )
                ContinueRating(rating = show.lastEpisodeRating)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_continue_dismiss, title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DISMISS_ICON_SIZE),
                )
            }
        }
    }
}

/**
 * The user's own score for the last episode watched, on the same five-star grid as the details
 * screen. Absent when that episode was never rated, so an unrated show keeps its two-fact card.
 */
@Composable
private fun ContinueRating(rating: Double?) {
    if (rating == null) return
    val description = stringResource(R.string.library_continue_rating_desc, oneDecimal(rating))
    StarRatingDisplay(
        rating = rating,
        starSize = CONTINUE_RATING_STAR,
        modifier = Modifier
            .padding(top = 1.dp)
            .clearAndSetSemantics { contentDescription = description },
    )
}

/** One muted fact of the card; both facts share this line height so the rows line up. */
@Composable
private fun ContinueFact(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The poster alone: 56×84 keeps the 2:3 frame without owning the card's height. */
@Composable
private fun ContinuePoster(show: ContinueWatchingShow, title: String) {
    Box(
        modifier = Modifier
            .width(POSTER_WIDTH)
            .aspectRatio(2f / 3f)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        CoilAsyncPoster(
            path = show.posterPath,
            contentDescription = title,
            mediaType = "tv",
            mediaId = show.mediaId,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Wide enough for the title plus both facts without ellipsis. */
private val CARD_WIDTH = 260.dp

/** Poster 84dp plus the card's own padding: the whole rail card is this one row. */
private val CARD_HEIGHT = 100.dp
private val CARD_PADDING = 8.dp
private val POSTER_WIDTH = 56.dp
private val DISMISS_ICON_SIZE = 18.dp
private val CONTINUE_RATING_STAR = 10.dp
