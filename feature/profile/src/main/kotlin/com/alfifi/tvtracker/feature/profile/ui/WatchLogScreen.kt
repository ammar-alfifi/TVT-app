@file:Suppress("TooManyFunctions") // one surface: app bar, filters, day groups, rows and two dialogs.

package com.alfifi.tvtracker.feature.profile.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvWatchDateDialog
import com.alfifi.tvtracker.core.ui.component.WideImageWithFallback
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.WatchLogFilter
import com.alfifi.tvtracker.feature.profile.WatchLogUiState
import com.alfifi.tvtracker.feature.profile.WatchLogViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/** Public entry point of the watch log: the account tab's full history screen. */
@Composable
fun WatchLogRoute(
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WatchLogViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val dateChangedMessage = stringResource(R.string.profile_log_date_changed)
    val undoLabel = stringResource(R.string.profile_log_undo)
    val itemRemovedMessage = stringResource(R.string.profile_log_item_removed)

    val writeFailedMessage = stringResource(R.string.profile_log_write_failed)
    LaunchedEffect(state.writeFailed) {
        if (state.writeFailed) {
            snackbarHostState.showSnackbar(writeFailedMessage)
            viewModel.onWriteFailureShown()
        }
    }

    // One collector for both undo flows: two collectors racing one SnackbarHostState made
    // the second snackbar queue behind (or replace) the first unpredictably.
    LaunchedEffect(viewModel) {
        kotlinx.coroutines.flow.merge(viewModel.events, viewModel.removalEvents)
            .collect { event ->
                val (message, undo) = when (event) {
                    is WatchLogViewModel.DateChangeEvent -> dateChangedMessage to {
                        viewModel.onUndoDateChange(
                            event.entry,
                            event.previousWatchedAt,
                            event.newWatchedAt,
                        )
                    }
                    else -> itemRemovedMessage to {
                        viewModel.onUndoRemove(
                            (event as WatchLogViewModel.RemovalEvent).entry,
                            event.previousWatchedAt,
                        )
                    }
                }
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) undo()
            }
    }

    WatchLogScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onMediaClick = onMediaClick,
        onFilterSelect = viewModel::onFilterSelect,
        onDateChange = viewModel::onDateChange,
        onRemove = viewModel::onRemove,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )
}

/**
 * «سجل المشاهدة»: every dated viewing, newest first, grouped by the day it was watched.
 *
 * The log is a projection of the watched flags rather than a second bookkeeping table, so it also
 * contains titles and episodes that arrived through a web import. Each row keeps the two actions a
 * log needs: moving the date (the viewing happened earlier than it was recorded) and removing the
 * entry (the mark was a mistake) — removing an entry clears the same watched flag the details
 * screen toggles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // one screen: filters, days, dialogs
internal fun WatchLogScreen(
    state: WatchLogUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onFilterSelect: (WatchLogFilter) -> Unit,
    onDateChange: (WatchLogEntry, Long) -> Unit,
    onRemove: (WatchLogEntry) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keyed by viewing identity + saveable: rotation must not dismiss the dialog mid-edit.
    var editingKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var removingKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val editing = editingKey?.let { key -> state.entries.firstOrNull { it.viewingKey() == key } }
    val removing = removingKey?.let { key -> state.entries.firstOrNull { it.viewingKey() == key } }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.profile_log_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.profile_log_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            // Read once per composition: the getter filters the whole log, and the branches
            // below used to run that filter twice (emptiness check, then the days argument).
            val visibleEntries = state.visible
            when {
                state.loadError -> LogErrorState(onRetry = onRetry)
                state.loading -> LogLoadingState()
                visibleEntries.isEmpty() -> LogEmptyState(
                    filter = state.filter,
                    onFilterSelect = onFilterSelect,
                )

                else -> LogDays(
                    entries = visibleEntries,
                    filter = state.filter,
                    onFilterSelect = onFilterSelect,
                    onMediaClick = onMediaClick,
                    onChangeDate = { editingKey = it.viewingKey() },
                    onRemove = { removingKey = it.viewingKey() },
                )
            }

            editing?.let { entry ->
                WatchDateDialog(
                    entry = entry,
                    onDismiss = { editingKey = null },
                    onConfirm = { picked -> onDateChange(entry, picked) },
                )
            }
            removing?.let { entry ->
                RemoveWatchDialog(
                    entry = entry,
                    onDismiss = { removingKey = null },
                    onConfirm = {
                        onRemove(entry)
                        removingKey = null
                    },
                )
            }
        }
    }
}

@Composable
@Suppress("LongMethod")
private fun LogLoadingState() {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    val dayLine = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    ShimmerSweepProvider {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = loadingDescription },
            contentPadding = PaddingValues(
                start = LogSpacing.Screen,
                end = LogSpacing.Screen,
                bottom = LogSpacing.Bottom,
            ),
        ) {
            item(key = "log-filter-skeleton") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = LogSpacing.Item),
                    horizontalArrangement = Arrangement.spacedBy(LogSpacing.Item),
                ) {
                    repeat(WATCH_LOG_FILTER_SKELETONS) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(WATCH_LOG_FILTER_WIDTH)
                                .height(WATCH_LOG_FILTER_HEIGHT)
                                .clip(MaterialTheme.shapes.extraLarge),
                        )
                    }
                }
            }
            item(key = "log-day-skeleton") {
                ShimmerBox(
                    modifier = Modifier
                        .padding(top = LogSpacing.Section, bottom = LogSpacing.Item)
                        .width(WATCH_LOG_DAY_WIDTH)
                        .height(dayLine)
                        .clip(MaterialTheme.shapes.small),
                )
            }
            items(count = WATCH_LOG_SKELETON_ROWS) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = LogSpacing.Item),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(THUMB_WIDTH)
                                .aspectRatio(THUMB_ART_RATIO)
                                .clip(MaterialTheme.shapes.medium),
                        )
                        Spacer(modifier = Modifier.width(LogSpacing.Section))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                        ) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.80f)
                                    .height(titleLine)
                                    .clip(MaterialTheme.shapes.small),
                            )
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.54f)
                                    .height(bodyLine)
                                    .clip(MaterialTheme.shapes.small),
                            )
                        }
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ShimmerBox(modifier = Modifier.size(20.dp).clip(CircleShape))
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LogErrorState(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(LogSpacing.Screen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.profile_log_error),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.size(LogSpacing.Item))
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.profile_log_retry))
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
                modifier = Modifier.padding(horizontal = LogSpacing.Screen),
            )
            LogMessage(
                title = stringResource(R.string.profile_log_filter_empty_title),
                description = stringResource(R.string.profile_log_filter_empty_desc),
                actionLabel = stringResource(R.string.profile_log_show_all),
                onAction = { onFilterSelect(WatchLogFilter.ALL) },
            )
        } else {
            LogMessage(
                title = stringResource(R.string.profile_log_empty_title),
                description = stringResource(R.string.profile_log_empty_desc),
            )
        }
    }
}

@Composable
private fun LogMessage(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(LogSpacing.Screen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.size(LogSpacing.Item))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.size(LogSpacing.Tight))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.size(LogSpacing.Item))
            TextButton(onClick = onAction) { Text(text = actionLabel) }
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
        horizontalArrangement = Arrangement.spacedBy(LogSpacing.Item),
        contentPadding = PaddingValues(vertical = LogSpacing.Item),
    ) {
        items(WatchLogFilter.entries, key = { it }) { filter ->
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
            start = LogSpacing.Screen,
            end = LogSpacing.Screen,
            bottom = LogSpacing.Bottom,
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
        today -> stringResource(R.string.profile_log_today)
        today.minusDays(1) -> stringResource(R.string.profile_log_yesterday)
        else -> remember(day) { day.formatted(FormatStyle.FULL) }
    }
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = LogSpacing.Section, bottom = LogSpacing.Item),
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
                .padding(vertical = LogSpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WatchLogThumb(entry = entry, title = primary)
            Spacer(modifier = Modifier.width(LogSpacing.Section))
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
                title = primary,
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
    title: String,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onChangeDate: () -> Unit,
    onRemove: () -> Unit,
) {
    Box {
        IconButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(
                    R.string.profile_log_entry_options_named,
                    title,
                ),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.profile_log_change_date)) },
                leadingIcon = { Icon(imageVector = Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onChangeDate()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.profile_log_remove)) },
                leadingIcon = { Icon(imageVector = Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onRemove()
                },
            )
        }
    }
}

/**
 * The row's 16:9 thumbnail: the work's wide cover, the same shape an episode still has, so a log
 * row never squeezes landscape art into a portrait poster box.
 */
@Composable
private fun WatchLogThumb(entry: WatchLogEntry, title: String) {
    Box(
        modifier = Modifier
            .width(THUMB_WIDTH)
            .aspectRatio(THUMB_ART_RATIO)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (entry.stillPath == null && entry.backdropPath == null && entry.posterPath == null) {
            Icon(
                imageVector = if (entry.isMovie) Icons.Filled.Movie else Icons.Filled.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        } else {
            WideImageWithFallback(
                title = title,
                stillPath = entry.stillPath,
                backdropPath = entry.backdropPath,
                posterPath = entry.posterPath,
                mediaType = entry.mediaType,
                mediaId = entry.mediaId,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun WatchLogEntry.primaryTitle(): String = when {
    !title.isBlank() -> title
    isEpisode && !episodeTitle.isNullOrBlank() -> episodeTitle.orEmpty()
    isEpisode -> stringResource(R.string.profile_log_episode)
    else -> stringResource(
        when {
            isAnime -> R.string.profile_log_anime
            isMovie -> R.string.profile_log_movie
            else -> R.string.profile_log_series
        },
    )
}

private fun WatchLogEntry.viewingKey(): String = "$mediaType|$mediaId|$season|$episode"

@Composable
private fun WatchLogEntry.secondaryLine(primary: String): String {
    if (isEpisode) {
        val seasonNumber = season
        val episodeNumber = episode
        val position = if (seasonNumber != null && episodeNumber != null) {
            stringResource(R.string.profile_log_episode_position, seasonNumber, episodeNumber)
        } else {
            null
        }
        val name = episodeTitle?.takeIf { it.isNotBlank() && it != primary }
        return listOfNotNull(position, name).joinToString(" · ")
            .ifEmpty { stringResource(R.string.profile_log_episode) }
    }
    return stringResource(
        when {
            isAnime -> R.string.profile_log_anime
            isMovie -> R.string.profile_log_movie
            else -> R.string.profile_log_series
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchDateDialog(
    entry: WatchLogEntry,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    TvWatchDateDialog(
        title = stringResource(R.string.profile_log_date_title),
        confirmLabel = stringResource(R.string.profile_log_save),
        dismissLabel = stringResource(R.string.profile_log_cancel),
        initialMillis = remember(entry.watchedAt) { entry.watchedAt },
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
private fun RemoveWatchDialog(
    entry: WatchLogEntry,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.profile_log_remove_title)) },
        text = {
            Text(
                text = stringResource(
                    when {
                        entry.isEpisode -> R.string.profile_log_remove_episode_desc
                        entry.isSeries -> R.string.profile_log_remove_series_desc
                        else -> R.string.profile_log_remove_title_desc
                    },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.profile_log_remove_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.profile_log_cancel))
            }
        },
    )
}

@Composable
private fun WatchLogFilter.labelRes(): Int = when (this) {
    WatchLogFilter.ALL -> R.string.profile_log_filter_all
    WatchLogFilter.MOVIES -> R.string.profile_log_filter_movies
    WatchLogFilter.SERIES -> R.string.profile_log_filter_series
    WatchLogFilter.ANIME -> R.string.profile_log_filter_anime
    WatchLogFilter.EPISODES -> R.string.profile_log_filter_episodes
}

/** Newest day first; entries inside a day keep their newest-first order. */
private fun List<WatchLogEntry>.groupByLocalDay(): List<Pair<LocalDate, List<WatchLogEntry>>> =
    groupBy { Instant.ofEpochMilli(it.watchedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
        .toList()
        .sortedByDescending { (day, _) -> day }

private fun LocalDate.formatted(style: FormatStyle): String =
    format(DateTimeFormatter.ofLocalizedDate(style).withLocale(Locale.getDefault().withWesternDigits()))

private object LogSpacing {
    val Screen = 20.dp
    val Section = 16.dp
    val Item = 8.dp
    val Tight = 4.dp
    val Bottom = 96.dp
}

private val THUMB_WIDTH = 96.dp
private const val THUMB_ART_RATIO = 16f / 9f
private const val WATCH_LOG_SKELETON_ROWS = 6
private const val WATCH_LOG_FILTER_SKELETONS = 3
private val WATCH_LOG_FILTER_WIDTH = 78.dp
private val WATCH_LOG_FILTER_HEIGHT = 32.dp
private val WATCH_LOG_DAY_WIDTH = 96.dp
