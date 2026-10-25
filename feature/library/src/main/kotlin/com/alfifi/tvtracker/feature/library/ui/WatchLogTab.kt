@file:Suppress("TooManyFunctions") // one surface: filters, day groups, rows and their two dialogs.

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.WatchLogFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * «السجل»: every dated viewing, newest first, grouped by the day it was watched.
 *
 * The log is a projection of the watched flags rather than a second bookkeeping table, so it also
 * contains titles and episodes that arrived through a web import. Each row keeps the two actions a
 * log needs: moving the date (the viewing happened earlier than it was recorded) and removing the
 * entry (the mark was a mistake) — removing an entry clears the same watched flag the details
 * screen toggles.
 */
@Composable
internal fun WatchLogTab(
    entries: List<WatchLogEntry>,
    filter: WatchLogFilter,
    onFilterSelect: (WatchLogFilter) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onDateChange: (WatchLogEntry, Long) -> Unit,
    onRemove: (WatchLogEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<WatchLogEntry?>(null) }
    var removing by remember { mutableStateOf<WatchLogEntry?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        if (entries.isEmpty()) {
            LogEmptyState(filter = filter, onFilterSelect = onFilterSelect)
        } else {
            LogDays(
                entries = entries,
                filter = filter,
                onFilterSelect = onFilterSelect,
                onMediaClick = onMediaClick,
                onChangeDate = { editing = it },
                onRemove = { removing = it },
            )
        }

        editing?.let { entry ->
            WatchDateDialog(
                entry = entry,
                onDismiss = { editing = null },
                onConfirm = { picked -> onDateChange(entry, picked) },
            )
        }
        removing?.let { entry ->
            RemoveWatchDialog(
                entry = entry,
                onDismiss = { removing = null },
                onConfirm = {
                    onRemove(entry)
                    removing = null
                },
            )
        }
    }
}

/** The empty log, with its filter chips above it when a filter is what emptied the list. */
@Composable
private fun LogEmptyState(
    filter: WatchLogFilter,
    onFilterSelect: (WatchLogFilter) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (filter != WatchLogFilter.ALL) {
            LogFilterRow(
                selected = filter,
                onSelect = onFilterSelect,
                modifier = Modifier.padding(horizontal = LibrarySpacing.Screen),
            )
            LibraryEmptyState(
                title = stringResource(R.string.library_log_filter_empty_title),
                description = stringResource(R.string.library_log_filter_empty_desc),
                icon = Icons.Filled.History,
                actionLabel = stringResource(R.string.library_log_show_all),
                onAction = { onFilterSelect(WatchLogFilter.ALL) },
            )
        } else {
            LibraryEmptyState(
                title = stringResource(R.string.library_log_empty_title),
                description = stringResource(R.string.library_log_empty_desc),
                icon = Icons.Filled.History,
            )
        }
    }
}

@Composable
private fun LogFilterRow(
    selected: WatchLogFilter,
    onSelect: (WatchLogFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        contentPadding = PaddingValues(vertical = LibrarySpacing.Item),
    ) {
        items(WatchLogFilter.entries) { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(text = stringResource(filter.labelRes())) },
            )
        }
    }
}

@Composable
private fun LogDays(
    entries: List<WatchLogEntry>,
    filter: WatchLogFilter,
    onFilterSelect: (WatchLogFilter) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onChangeDate: (WatchLogEntry) -> Unit,
    onRemove: (WatchLogEntry) -> Unit,
) {
    val groups = remember(entries) { entries.groupByLocalDay() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            bottom = LibrarySpacing.FabSpace,
        ),
    ) {
        // Every section scrolls as a whole: the chips are the first item of the log, not a bar
        // pinned above it.
        item(key = "log-filters") {
            LogFilterRow(selected = filter, onSelect = onFilterSelect)
        }
        groups.forEach { (day, dayEntries) ->
            item(key = "day-$day") { LogDayHeader(day) }
            items(items = dayEntries, key = { it.key }) { entry ->
                WatchLogRow(
                    entry = entry,
                    onOpen = { onMediaClick(entry.toSummary()) },
                    onChangeDate = { onChangeDate(entry) },
                    onRemove = { onRemove(entry) },
                )
            }
        }
    }
}

@Composable
private fun LogDayHeader(day: LocalDate) {
    val today = LocalDate.now()
    val label = when (day) {
        today -> stringResource(R.string.library_log_today)
        today.minusDays(1) -> stringResource(R.string.library_log_yesterday)
        else -> remember(day) { day.formatted(FormatStyle.FULL) }
    }
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = LibrarySpacing.Section, bottom = LibrarySpacing.Item),
    )
}

@Composable
private fun WatchLogRow(
    entry: WatchLogEntry,
    onOpen: () -> Unit,
    onChangeDate: () -> Unit,
    onRemove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val primary = entry.primaryTitle()
    val secondary = entry.secondaryLine(primary)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(vertical = LibrarySpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WatchLogPoster(entry = entry, title = primary)
            Spacer(modifier = Modifier.width(LibrarySpacing.Section))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = primary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            WatchLogRowMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                onOpen = { menuOpen = true },
                onChangeDate = onChangeDate,
                onRemove = onRemove,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun WatchLogRowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onChangeDate: () -> Unit,
    onRemove: () -> Unit,
) {
    Box {
        IconButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.library_log_entry_options),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_log_change_date)) },
                leadingIcon = { Icon(imageVector = Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onChangeDate()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_log_remove)) },
                leadingIcon = { Icon(imageVector = Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onRemove()
                },
            )
        }
    }
}

@Composable
private fun WatchLogPoster(entry: WatchLogEntry, title: String) {
    Box(
        modifier = Modifier
            .size(width = POSTER_WIDTH, height = POSTER_HEIGHT)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (entry.posterPath != null) {
            CoilAsyncPoster(
                path = entry.posterPath,
                contentDescription = title,
                mediaType = entry.mediaType,
                mediaId = entry.mediaId,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = if (entry.isMovie) Icons.Filled.Movie else Icons.Filled.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun WatchLogEntry.primaryTitle(): String = when {
    !title.isBlank() -> title
    isEpisode && !episodeTitle.isNullOrBlank() -> episodeTitle.orEmpty()
    isEpisode -> stringResource(R.string.library_log_episode)
    else -> stringResource(if (isMovie) R.string.library_log_movie else R.string.library_log_series)
}

@Composable
private fun WatchLogEntry.secondaryLine(primary: String): String {
    if (isEpisode) {
        val position = stringResource(
            R.string.library_log_episode_position,
            season ?: 0,
            episode ?: 0,
        )
        val name = episodeTitle?.takeIf { it.isNotBlank() && it != primary }
        return if (name == null) position else "$position · $name"
    }
    return stringResource(if (isMovie) R.string.library_log_movie else R.string.library_log_series)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchDateDialog(
    entry: WatchLogEntry,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = remember(entry.watchedAt) {
            entry.watchedAt.toUtcDateMillis()
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { onConfirm(it.toLocalNoonMillis()) }
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.library_log_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    ) {
        DatePicker(state = state, showModeToggle = false)
    }
}

@Composable
private fun RemoveWatchDialog(
    entry: WatchLogEntry,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_log_remove_title)) },
        text = {
            Text(
                text = stringResource(
                    when {
                        entry.isEpisode -> R.string.library_log_remove_episode_desc
                        entry.isSeries -> R.string.library_log_remove_series_desc
                        else -> R.string.library_log_remove_title_desc
                    },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.library_log_remove_confirm),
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

@Composable
private fun WatchLogFilter.labelRes(): Int = when (this) {
    WatchLogFilter.ALL -> R.string.library_log_filter_all
    WatchLogFilter.MOVIES -> R.string.library_log_filter_movies
    WatchLogFilter.SERIES -> R.string.library_log_filter_series
    WatchLogFilter.EPISODES -> R.string.library_log_filter_episodes
}

/** Newest day first; entries inside a day keep their newest-first order. */
private fun List<WatchLogEntry>.groupByLocalDay(): List<Pair<LocalDate, List<WatchLogEntry>>> =
    groupBy { Instant.ofEpochMilli(it.watchedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
        .toList()
        .sortedByDescending { (day, _) -> day }

private fun LocalDate.formatted(style: FormatStyle): String =
    format(DateTimeFormatter.ofLocalizedDate(style).withLocale(Locale.getDefault()))

/** The picker works in UTC days; the log stores the local day at noon to survive DST. */
private fun Long.toUtcDateMillis(): Long =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalNoonMillis(): Long =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
        .atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private val POSTER_WIDTH = 56.dp
private val POSTER_HEIGHT = 84.dp
