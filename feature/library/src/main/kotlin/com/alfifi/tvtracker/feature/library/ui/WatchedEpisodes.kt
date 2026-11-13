package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.ui.component.PosterPlaceholder
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.library.PinnedSort
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.WatchedCategory

/**
 * The episodes section of «تمت المشاهدة»: one row per viewing, newest first.
 *
 * A series completion used to collapse its episodes into a single log entry, so a specific
 * episode's date could not be corrected after the fact — and nothing listed the episode rows
 * themselves. Every row here is a real `episodes` row and every action writes that row.
 */
@Composable
internal fun WatchedEpisodesList(
    episodes: List<WatchedEpisode>,
    showTitles: Map<Long, String>,
    onOpen: (WatchedEpisode) -> Unit,
    onChangeDate: (WatchedEpisode) -> Unit,
    onRemove: (WatchedEpisode) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (episodes.isEmpty()) {
        LibraryEmptyState(
            title = stringResource(R.string.library_empty_watched_episodes_title),
            description = stringResource(R.string.library_empty_watched_episodes_desc),
            icon = Icons.Filled.PlayCircle,
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabInset,
        ),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        items(episodes, key = { "${it.showId}-${it.season}-${it.episode}" }) { episode ->
            WatchedEpisodeRow(
                episode = episode,
                showTitle = showTitles[episode.showId].orEmpty(),
                onOpen = { onOpen(episode) },
                onChangeDate = { onChangeDate(episode) },
                onRemove = { onRemove(episode) },
            )
        }
    }
}

@Composable
private fun WatchedEpisodeRow(
    episode: WatchedEpisode,
    showTitle: String,
    onOpen: () -> Unit,
    onChangeDate: () -> Unit,
    onRemove: () -> Unit,
) {
    val name = showTitle.ifBlank { stringResource(R.string.library_episode_default, episode.episode) }
    val code = stringResource(R.string.library_continue_last, episode.season, episode.episode)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(LibrarySpacing.Item),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            WatchedEpisodeStill(stillPath = episode.stillPath, title = name)
            WatchedEpisodeIdentity(
                episode = episode,
                name = name,
                code = code,
                modifier = Modifier.weight(1f),
            )
            WatchedEpisodeMenu(
                label = "$name · $code",
                onChangeDate = onChangeDate,
                onRemove = onRemove,
            )
        }
    }
}

/** The episode's own still, or the title's initial place — never an empty box. */
@Composable
private fun WatchedEpisodeStill(stillPath: String?, title: String) {
    Box(
        modifier = Modifier
            .width(112.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (stillPath.isNullOrBlank()) {
            PosterPlaceholder(title = title, modifier = Modifier.fillMaxSize())
        } else {
            TvRemoteImage(
                url = if (isDirectImage(stillPath)) stillPath else TmdbImages.still(stillPath),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Show, S/E pair, episode name and the day it was watched. */
@Composable
private fun WatchedEpisodeIdentity(
    episode: WatchedEpisode,
    name: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = code,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        episode.title?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        episode.watchedAt?.let { stamp ->
            Text(
                text = stringResource(R.string.library_row_dated_watched, formatListDate(stamp)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** The two corrections a viewing needs: when it happened, and taking it back. */
@Composable
private fun WatchedEpisodeMenu(
    label: String,
    onChangeDate: () -> Unit,
    onRemove: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.library_item_more_named, label),
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_change_watch_date)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.CalendarMonth, contentDescription = null)
                },
                onClick = {
                    open = false
                    onChangeDate()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_unwatch_episode)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.VisibilityOff, contentDescription = null)
                },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}

/** The row's own summary, used when a callback needs the work behind the episode. */
internal fun WatchedEpisode.toSummary(): MediaSummary = MediaSummary(
    mediaId = showId,
    mediaType = mediaType,
    title = title.orEmpty(),
    originalTitle = null,
    posterPath = null,
    backdropPath = null,
    overview = null,
    releaseDate = null,
    imdbRating = null,
    ratingSource = null,
    genreIds = emptyList(),
    runtimeMinutes = null,
)

/** The three sections of «تمت المشاهدة» and the ordering menu — no mixed «الكل» chip. */
@Composable
internal fun WatchedControls(
    category: WatchedCategory,
    sort: PinnedSort,
    onCategory: (WatchedCategory) -> Unit,
    onSort: (PinnedSort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WatchedCategory.entries.forEach { entry ->
                WatchedChip(
                    label = stringResource(
                        when (entry) {
                            WatchedCategory.FILMS -> R.string.library_kind_movies
                            WatchedCategory.SERIES -> R.string.library_kind_series
                            WatchedCategory.EPISODES -> R.string.library_list_type_episode
                        },
                    ),
                    selected = category == entry,
                    onClick = { onCategory(entry) },
                )
            }
        }
        SortMenu(
            options = sortOptions(),
            selectedIndex = PinnedSort.entries.indexOf(sort),
            onSelect = { index -> onSort(PinnedSort.entries[index]) },
            contentDescription = stringResource(R.string.library_sort_menu),
        )
    }
}

/** One section chip; the same shape every library filter row uses. */
@Composable
private fun WatchedChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

/**
 * The date of one viewing, at local noon so it reads as the same day across a DST edge — the same
 * convention the watch log and the details screen use.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun WatchedDateDialog(
    initial: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val picker = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = (initial ?: System.currentTimeMillis()).toUtcDateMillis(),
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = picker.selectedDateMillis != null,
                onClick = {
                    picker.selectedDateMillis?.let { onConfirm(it.toLocalNoonMillis()) }
                    onDismiss()
                },
            ) { Text(text = stringResource(R.string.library_date_save)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    ) {
        androidx.compose.material3.DatePicker(state = picker, showModeToggle = false)
    }
}

private fun Long.toUtcDateMillis(): Long =
    java.time.Instant.ofEpochMilli(this)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(java.time.ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

private fun Long.toLocalNoonMillis(): Long =
    java.time.Instant.ofEpochMilli(this)
        .atZone(java.time.ZoneOffset.UTC)
        .toLocalDate()
        .atTime(12, 0)
        .atZone(java.time.ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
