package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.ui.component.ArtBackdrop
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.PosterPlaceholder
import com.alfifi.tvtracker.core.ui.component.StarRatingDisplay
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.isDirectImagePath
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.PinnedSort
import com.alfifi.tvtracker.feature.library.R

/**
 * The episodes category of «تقييماتي»: one quiet row per episode the user scored.
 *
 * A title row can lean on its poster, but an episode is identified by its show and its S/E pair,
 * so the row leads with a 16:9 still and says both in words. The score itself is drawn with the
 * same five-star run the details screen uses, so the user reads one rating language everywhere.
 */
@Composable
internal fun RatedEpisodesList(
    episodes: List<RatedEpisode>,
    onMediaClick: (MediaSummary) -> Unit,
    onEdit: (RatedEpisode) -> Unit,
    onRemove: (RatedEpisode) -> Unit,
    onShare: (RatedEpisode) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (episodes.isEmpty()) {
        LibraryEmptyState(
            title = stringResource(R.string.library_empty_rated_episodes_title),
            description = stringResource(R.string.library_empty_rated_episodes_desc),
            icon = Icons.Filled.Star,
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvSpacing.md,
            end = TvSpacing.md,
            top = TvSpacing.xs,
            bottom = TvSpacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        items(episodes, key = { it.key }) { episode ->
            RatedEpisodeRow(
                episode = episode,
                onOpen = { onMediaClick(episode.toSummary()) },
                onEdit = { onEdit(episode) },
                onRemove = { onRemove(episode) },
                onShare = { onShare(episode) },
            )
        }
    }
}

/** One episode row: still, show identity, S/E pair, episode name, score and its date. */
@Composable
private fun RatedEpisodeRow(
    episode: RatedEpisode,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showTitle = episode.showTitle.ifBlank {
        stringResource(R.string.library_rated_episode_show_fallback)
    }
    val episodeCode = stringResource(
        R.string.library_continue_last,
        episode.season,
        episode.episode,
    )
    val ratingDescription = episode.rating?.let { rating ->
        stringResource(R.string.library_rated_episode_rating_desc, RatingFormat.oneDecimal(rating))
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Box {
            ArtBackdrop(path = episode.stillPath)
            Row(
                modifier = Modifier.padding(TvSpacing.xs),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                EpisodeThumbnail(
                    stillPath = episode.stillPath,
                    posterPath = episode.posterPath,
                    title = showTitle,
                )
                EpisodeSummary(
                    episode = episode,
                    showTitle = showTitle,
                    episodeCode = episodeCode,
                    ratingDescription = ratingDescription,
                    modifier = Modifier.weight(1f),
                )
                EpisodeMenu(
                    showTitle = showTitle,
                    season = episode.season,
                    episodeNumber = episode.episode,
                    rating = episode.rating,
                    canShare = episode.rating != null || !episode.review.isNullOrBlank(),
                    onEdit = onEdit,
                    onRemove = onRemove,
                    onShare = onShare,
                )
            }
        }
    }
}

/** The identity block and the score block under it, in one column. */
@Composable
private fun EpisodeSummary(
    episode: RatedEpisode,
    showTitle: String,
    episodeCode: String,
    ratingDescription: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        EpisodeIdentity(
            showTitle = showTitle,
            episodeCode = episodeCode,
            episodeTitle = episode.episodeTitle,
        )
        EpisodeScore(
            rating = episode.rating,
            review = episode.review?.takeIf { it.isNotBlank() },
            liked = episode.isLiked,
            date = episode.date,
            description = ratingDescription,
        )
    }
}

/** The show, the S/E pair and the episode's own name — the three facts that identify a row. */
@Composable
private fun EpisodeIdentity(showTitle: String, episodeCode: String, episodeTitle: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = showTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = episodeCode,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        episodeTitle?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The user's marks: the heart, the five-star run with its number, the review they wrote, then the
 * date. A row can exist for the review alone (see the DAO), so every mark is drawn only when it
 * is there — the review is never hidden behind a score that was not given.
 */
@Composable
private fun EpisodeScore(
    rating: Double?,
    review: String?,
    liked: Boolean,
    date: Long?,
    description: String?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (liked || rating != null) {
            Row(
                modifier = Modifier.padding(top = TvSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (liked) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = stringResource(R.string.library_meta_liked_desc),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(LIKED_ICON_SIZE),
                    )
                }
                if (rating != null) {
                    StarRatingDisplay(
                        rating = rating,
                        starSize = EPISODE_STAR_SIZE,
                        modifier = Modifier.clearAndSetSemantics {
                            description?.let { contentDescription = it }
                        },
                    )
                    Text(
                        text = RatingFormat.oneDecimal(rating),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        review?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = REVIEW_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        date?.let { stamp ->
            Text(
                text = stringResource(R.string.library_row_dated_rated, formatListDate(stamp)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The episode's still when TMDB has one, its show's poster otherwise, never an empty box. */
@Composable
private fun EpisodeThumbnail(
    stillPath: String?,
    posterPath: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(EPISODE_THUMB_WIDTH)
            .aspectRatio(EPISODE_THUMB_RATIO)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        when {
            !stillPath.isNullOrBlank() -> TvRemoteImage(
                url = if (isDirectImagePath(stillPath)) stillPath else TmdbImages.still(stillPath),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )

            !posterPath.isNullOrBlank() -> CoilAsyncPoster(
                path = posterPath,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )

            else -> PosterPlaceholder(title = title, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Edit the score or clear it. The row itself already opens the show, so no third entry. */
@Composable
private fun EpisodeMenu(
    showTitle: String,
    season: Int,
    episodeNumber: Int,
    rating: Double?,
    canShare: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onShare: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(
                    R.string.library_rated_episode_menu,
                    showTitle,
                    season,
                    episodeNumber,
                ),
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = rating?.let {
                            stringResource(R.string.library_item_rate_edit, RatingFormat.oneDecimal(it))
                        } ?: stringResource(R.string.library_item_rate),
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = {
                    open = false
                    onEdit()
                },
            )
            if (canShare) EpisodeShareMenuItem(onShare = onShare, onDismiss = { open = false })
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.library_rated_episode_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}

/** The rating share entry of an episode row menu. */
@Composable
private fun EpisodeShareMenuItem(onShare: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text = stringResource(R.string.library_item_share_rating)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = null,
            )
        },
        onClick = {
            onDismiss()
            onShare()
        },
    )
}

/** A category's one control row: how many ratings it holds, and the shared sort menu. */
@Composable
internal fun RatedCategoryControls(
    countLabel: String,
    sort: PinnedSort,
    onSort: (PinnedSort) -> Unit,
    animeOnly: Boolean = false,
    onAnimeOnlyToggle: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = countLabel,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        // The same anime chip the other pinned lists carry: the filter already applies in
        // the uiState, it was only unreachable from the rated screens.
        KindChip(
            label = stringResource(R.string.library_anime_only),
            selected = animeOnly,
            onClick = onAnimeOnlyToggle,
        )
        SortMenu(
            options = sortOptions(),
            selectedIndex = PinnedSort.entries.indexOf(sort),
            onSelect = { index -> onSort(PinnedSort.entries[index]) },
            contentDescription = stringResource(R.string.library_sort_menu),
        )
    }
}

/** Clearing an episode's score is one decision; the episode and its review are untouched. */
@Composable
internal fun RemoveRatedEpisodeDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_rated_episode_remove_title)) },
        text = { Text(text = stringResource(R.string.library_rated_episode_remove_desc)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.library_rated_episode_remove),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

/** The count line above the episode rows; a plural so Arabic never says «1 حلقة». */
@Composable
internal fun ratedEpisodesCount(count: Int): String =
    pluralStringResource(R.plurals.library_rated_episodes_count, count, count)

private val EPISODE_THUMB_WIDTH = 112.dp
private const val EPISODE_THUMB_RATIO = 16f / 9f
private val EPISODE_STAR_SIZE = 15.dp

private val LIKED_ICON_SIZE = 14.dp

/** Two lines: enough for a written verdict, short of turning the row into a wall of text. */
private const val REVIEW_MAX_LINES = 2
