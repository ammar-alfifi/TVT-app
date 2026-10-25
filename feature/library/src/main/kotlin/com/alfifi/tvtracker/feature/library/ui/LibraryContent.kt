@file:Suppress("TooManyFunctions") // one cohesive screen: header, tab bar, filters and grids.

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.feature.library.LibraryTab
import com.alfifi.tvtracker.feature.library.LibraryUiState
import com.alfifi.tvtracker.feature.library.MediaSort
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatingFilter
import com.alfifi.tvtracker.feature.library.RatingSort
import com.alfifi.tvtracker.feature.library.WatchLogFilter
import com.alfifi.tvtracker.feature.library.comparator
import kotlinx.coroutines.launch

/**
 * The library screen: four sections, a compact counts bar and the lists manager.
 *
 * Layout decisions that matter:
 * - the four sections are equal-width cells that carry their own count, so navigation and the
 *   numbers a user checks first are the same object — no separate counter strip to scroll past;
 * - every tab keeps its own scroll position;
 * - each section scrolls as one surface — filter row, trail and toolbar included — so no header
 *   permanently eats a strip of the shelf;
 * - grids reserve bottom space for the navigation bar so the last row stays reachable.
 */
@Suppress("LongParameterList", "LongMethod") // one shell: app bar, tabs and the content switch.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    state: LibraryUiState,
    snackbarHostState: SnackbarHostState,
    onTabSelect: (LibraryTab) -> Unit,
    onKindSelect: (MediaKind?) -> Unit,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onMediaSortSelect: (MediaSort) -> Unit,
    onLogFilterSelect: (WatchLogFilter) -> Unit,
    onLogDateChange: (WatchLogEntry, Long) -> Unit,
    onLogRemove: (WatchLogEntry) -> Unit,
    onContinueWatchingToggle: () -> Unit,
    onContinueWatchingDismiss: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndo: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditList: (Long) -> Unit,
    onEditSmartList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onCreateFolder: (String, Long?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onMoveList: (Long, Long?) -> Unit,
    onImportClick: () -> Unit,
    onExportWebBackup: () -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val continueDismissedMessage = stringResource(R.string.library_continue_dismissed)
    val continueUndoLabel = stringResource(R.string.library_continue_undo)

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                LibraryTopBar(
                    stats = state.stats,
                    canExport = state.lists.isNotEmpty(),
                    onImportClick = onImportClick,
                    onExportWebBackup = onExportWebBackup,
                )
                LibrarySectionBar(
                    selected = state.tab,
                    countOf = state::sectionCount,
                    onTabSelect = onTabSelect,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                state.loadError -> LibraryErrorState(onRetry = onRetry)
                state.loading && state.isEmptyLibrary -> LibraryLoadingState()
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    if (state.continueWatching.isNotEmpty()) {
                        ContinueWatchingRail(
                            shows = state.continueWatching,
                            collapsed = state.continueWatchingCollapsed,
                            onToggle = onContinueWatchingToggle,
                            onDismissShow = { show ->
                                onContinueWatchingDismiss(show)
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = continueDismissedMessage,
                                        actionLabel = continueUndoLabel,
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        onContinueWatchingUndo(show.mediaId)
                                    }
                                }
                            },
                            onMediaClick = onMediaClick,
                        )
                    }
                    LibraryTabContent(
                        state = state,
                        onKindSelect = onKindSelect,
                        onFilterSelect = onFilterSelect,
                        onSortSelect = onSortSelect,
                        onMediaSortSelect = onMediaSortSelect,
                        onLogFilterSelect = onLogFilterSelect,
                        onLogDateChange = onLogDateChange,
                        onLogRemove = onLogRemove,
                        onClearFilters = onClearFilters,
                        onMediaClick = onMediaClick,
                        onListClick = onListClick,
                        onCreateList = onCreateList,
                        onCreateSmartList = onCreateSmartList,
                        onEditList = onEditList,
                        onEditSmartList = onEditSmartList,
                        onDeleteList = onDeleteList,
                        onCreateFolder = onCreateFolder,
                        onRenameFolder = onRenameFolder,
                        onDeleteFolder = onDeleteFolder,
                        onMoveList = onMoveList,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** True only when every stream is still empty — used to pick between a loader and real content. */
private val LibraryUiState.isEmptyLibrary: Boolean
    get() = watchlist.isEmpty() && watched.isEmpty() && rated.isEmpty() &&
        watchLog.isEmpty() && lists.isEmpty() && folders.isEmpty()

/** The count each section cell shows; the lists cell counts every list, folders excluded. */
internal fun LibraryUiState.sectionCount(tab: LibraryTab): Int = when (tab) {
    LibraryTab.WATCHLIST -> stats.watchlist
    LibraryTab.WATCHED -> stats.watched
    LibraryTab.RATED -> stats.rated
    LibraryTab.LOG -> watchLog.size
    LibraryTab.LISTS -> lists.size
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryTopBar(
    stats: LibraryStats,
    canExport: Boolean,
    onImportClick: () -> Unit,
    onExportWebBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Column {
                Text(text = stringResource(R.string.library_title))
                LibraryStatsSummary(stats)
            }
        },
        actions = {
            LibraryOverflowMenu(
                canExport = canExport,
                onImport = onImportClick,
                onExportAll = onExportWebBackup,
            )
        },
    )
}

/**
 * The four sections as equal-width cells: icon and count on top, the section name underneath.
 *
 * Counts replace the old separate counter strip — the number sits on the control that opens the
 * section it counts, which is both denser and less ambiguous.
 */
@Composable
private fun LibrarySectionBar(
    selected: LibraryTab,
    countOf: (LibraryTab) -> Int,
    onTabSelect: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen)
            .padding(bottom = LibrarySpacing.Item),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        LibraryTab.entries.forEach { tab ->
            SectionCell(
                tab = tab,
                selected = selected == tab,
                count = countOf(tab),
                onClick = { onTabSelect(tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SectionCell(
    tab: LibraryTab,
    selected: Boolean,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(tab.labelRes())
    val description = stringResource(R.string.library_tab_count_desc, name, count)
    Surface(
        onClick = onClick,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        shape = MaterialTheme.shapes.large,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.semantics {
            role = Role.Tab
            this.selected = selected
            contentDescription = description
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Tight, vertical = LibrarySpacing.Item),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = tab.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Text(
                text = stringResource(tab.shortLabelRes()),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun LibraryTab.icon(): ImageVector = when (this) {
    LibraryTab.WATCHLIST -> Icons.Filled.Bookmark
    LibraryTab.WATCHED -> Icons.Filled.CheckCircle
    LibraryTab.RATED -> Icons.Filled.Star
    LibraryTab.LOG -> Icons.Filled.History
    LibraryTab.LISTS -> Icons.Filled.PlaylistPlay
}

/**
 * The three library-wide counters, folded into the title as one quiet line.
 *
 * They used to be a full card above every grid; the numbers themselves are worth keeping, the card
 * was not — it pushed the posters down and repeated the section counts right above it.
 */
@Composable
private fun LibraryStatsSummary(stats: LibraryStats, modifier: Modifier = Modifier) {
    val liked = pluralStringResource(R.plurals.library_likes_count, stats.liked, stats.liked)
    val episodes = episodesCount(stats.watchedEpisodes)
    val seasons = seasonsCount(stats.completedSeasons)
    val separator = stringResource(R.string.library_stats_separator)
    val parts = buildList {
        if (stats.liked > 0) add(liked)
        if (stats.watchedEpisodes > 0) add(episodes)
        if (stats.completedSeasons > 0) add(seasons)
    }
    Text(
        text = if (parts.isEmpty()) {
            stringResource(R.string.library_stats_empty)
        } else {
            parts.joinToString(separator)
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Screen-level transfer actions, available from every section instead of hiding inside the lists. */
@Composable
private fun LibraryOverflowMenu(
    canExport: Boolean,
    onImport: () -> Unit,
    onExportAll: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var confirmExport by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.library_library_options),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_action_import_lists)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.FileDownload, contentDescription = null)
                },
                onClick = {
                    open = false
                    onImport()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_action_export_all)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.FileUpload, contentDescription = null)
                },
                enabled = canExport,
                onClick = {
                    open = false
                    confirmExport = true
                },
            )
        }
    }
    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text(text = stringResource(R.string.library_action_export_all_web)) },
            text = { Text(text = stringResource(R.string.library_saved_offline_hint)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmExport = false
                        onExportAll()
                    },
                ) { Text(text = stringResource(R.string.library_export_share)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) {
                    Text(text = stringResource(R.string.library_cancel))
                }
            },
        )
    }
}

@Suppress("LongParameterList", "LongMethod") // one exhaustive dispatch over the five sections.
@Composable
private fun LibraryTabContent(
    state: LibraryUiState,
    onKindSelect: (MediaKind?) -> Unit,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onMediaSortSelect: (MediaSort) -> Unit,
    onLogFilterSelect: (WatchLogFilter) -> Unit,
    onLogDateChange: (WatchLogEntry, Long) -> Unit,
    onLogRemove: (WatchLogEntry) -> Unit,
    onClearFilters: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditList: (Long) -> Unit,
    onEditSmartList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onCreateFolder: (String, Long?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onMoveList: (Long, Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val watchlistState = rememberLazyGridState()
    val watchedState = rememberLazyGridState()
    val ratedState = rememberLazyGridState()

    Box(modifier = modifier.fillMaxSize()) {
        when (state.tab) {
            LibraryTab.WATCHLIST -> MediaGrid(
                entries = state.watchlist,
                kind = state.kind,
                onKindSelect = onKindSelect,
                sort = state.sort,
                onSortSelect = onMediaSortSelect,
                emptyTitleRes = R.string.library_empty_watchlist_title,
                emptyDescRes = R.string.library_empty_watchlist_desc,
                emptyIcon = Icons.Filled.Bookmark,
                filtered = state.kind != null,
                onClearFilters = onClearFilters,
                onMediaClick = onMediaClick,
                gridState = watchlistState,
            )

            LibraryTab.WATCHED -> MediaGrid(
                entries = state.watched,
                kind = state.kind,
                onKindSelect = onKindSelect,
                sort = state.sort,
                onSortSelect = onMediaSortSelect,
                emptyTitleRes = R.string.library_empty_watched_title,
                emptyDescRes = R.string.library_empty_watched_desc,
                emptyIcon = Icons.Filled.CheckCircle,
                filtered = state.kind != null,
                onClearFilters = onClearFilters,
                onMediaClick = onMediaClick,
                gridState = watchedState,
            )

            LibraryTab.RATED -> RatedTab(
                state = state,
                onFilterSelect = onFilterSelect,
                onSortSelect = onSortSelect,
                onClearFilters = onClearFilters,
                onMediaClick = onMediaClick,
                gridState = ratedState,
            )

            LibraryTab.LOG -> WatchLogTab(
                entries = state.visibleWatchLog,
                filter = state.logFilter,
                onFilterSelect = onLogFilterSelect,
                onMediaClick = onMediaClick,
                onDateChange = onLogDateChange,
                onRemove = onLogRemove,
            )

            LibraryTab.LISTS -> ListsHubTab(
                hub = state.hub,
                onListClick = onListClick,
                onEditList = onEditList,
                onDeleteList = onDeleteList,
                onCreateFolder = onCreateFolder,
                onRenameFolder = onRenameFolder,
                onDeleteFolder = onDeleteFolder,
                onMoveList = onMoveList,
                onCreateList = onCreateList,
                onCreateSmartList = onCreateSmartList,
                onEditSmartList = onEditSmartList,
            )
        }
    }
}

@Composable
internal fun LibraryTab.labelRes(): Int = when (this) {
    LibraryTab.WATCHLIST -> R.string.library_tab_watchlist
    LibraryTab.WATCHED -> R.string.library_tab_watched
    LibraryTab.RATED -> R.string.library_tab_rated
    LibraryTab.LOG -> R.string.library_tab_log
    LibraryTab.LISTS -> R.string.library_tab_lists
}

/** The one-word name the section cell has room for; the full name stays in the description. */
@Composable
private fun LibraryTab.shortLabelRes(): Int = when (this) {
    LibraryTab.WATCHLIST -> R.string.library_tab_short_watchlist
    LibraryTab.WATCHED -> R.string.library_tab_short_watched
    LibraryTab.RATED -> R.string.library_tab_short_rated
    LibraryTab.LOG -> R.string.library_tab_short_log
    LibraryTab.LISTS -> R.string.library_tab_short_lists
}

@Composable
private fun RatingFilter.labelRes(): Int = when (this) {
    RatingFilter.ALL -> R.string.library_filter_all
    RatingFilter.MOVIE -> R.string.library_kind_movies
    RatingFilter.SERIES -> R.string.library_kind_series
}

@Composable
private fun RatingSort.labelRes(): Int = when (this) {
    RatingSort.RECENT -> R.string.library_sort_recent
    RatingSort.HIGHEST -> R.string.library_sort_highest
    RatingSort.LOWEST -> R.string.library_sort_lowest
}

@Composable
private fun MediaSort.labelRes(): Int = when (this) {
    MediaSort.RECENT -> R.string.library_sort_recent
    MediaSort.TITLE -> R.string.library_sort_title
    MediaSort.RATING -> R.string.library_sort_rating
}

/** One filter chip: its label plus whether it is the active choice. */
private data class FilterChipSpec(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * The single control row above a grid: the kind chips and the ordering menu.
 *
 * Keeping both on one line is what removed the second segmented row: filtering stays a single tap
 * and the ordering became a compact menu instead of three permanent buttons.
 */
@Composable
private fun LibraryFilterBar(
    chips: List<FilterChipSpec>,
    sortOptions: List<String>,
    selectedSort: Int,
    onSortSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            chips.forEach { chip ->
                FilterChip(
                    selected = chip.selected,
                    onClick = chip.onClick,
                    label = {
                        Text(text = chip.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
        }
        SortMenu(
            options = sortOptions,
            selectedIndex = selectedSort,
            onSelect = onSortSelect,
            contentDescription = stringResource(R.string.library_sort_menu),
        )
    }
}

/**
 * The compact ordering menu: a chip that names the active order and opens the list of orders.
 *
 * The description is passed in because the library and the lists hub sort different things, and a
 * screen reader should hear which one this chip belongs to.
 */
@Composable
internal fun SortMenu(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        // The chip names the active order: a bare sort icon never told the user what the grid was
        // currently sorted by, so the same icon looked like an unselected filter.
        AssistChip(
            onClick = { open = true },
            label = {
                Text(
                    text = options.getOrElse(selectedIndex) { options.firstOrNull().orEmpty() },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(18.dp),
                )
            },
            modifier = Modifier.heightIn(min = MinTouchTarget),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(text = label) },
                    trailingIcon = {
                        if (index == selectedIndex) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = stringResource(R.string.library_sort_active),
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun MediaGrid(
    entries: List<LibraryEntry>,
    kind: MediaKind?,
    onKindSelect: (MediaKind?) -> Unit,
    sort: MediaSort,
    onSortSelect: (MediaSort) -> Unit,
    emptyTitleRes: Int,
    emptyDescRes: Int,
    emptyIcon: ImageVector,
    filtered: Boolean,
    onClearFilters: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val sorted = remember(entries, sort) { entries.sortedWith(sort.comparator()) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = CARD_MIN_WIDTH),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabInset,
        ),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
            LibraryFilterBar(
                chips = kindChips(kind, onKindSelect),
                sortOptions = MediaSort.entries.map { stringResource(it.labelRes()) },
                selectedSort = MediaSort.entries.indexOf(sort),
                onSortSelect = { index -> onSortSelect(MediaSort.entries[index]) },
            )
        }
        if (sorted.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                MediaGridEmptyState(
                    filtered = filtered,
                    emptyTitleRes = emptyTitleRes,
                    emptyDescRes = emptyDescRes,
                    emptyIcon = emptyIcon,
                    onClearFilters = onClearFilters,
                )
            }
        } else {
            items(sorted, key = { entry -> entry.key }) { entry ->
                TvLibraryCard(entry = entry, onClick = { onMediaClick(entry.toSummary()) })
            }
        }
    }
}

/** The watchlist/watched chips: every kind, only movies, only series. */
@Composable
private fun kindChips(kind: MediaKind?, onSelect: (MediaKind?) -> Unit): List<FilterChipSpec> = listOf(
    FilterChipSpec(
        label = stringResource(R.string.library_kind_all),
        selected = kind == null,
        onClick = { onSelect(null) },
    ),
    FilterChipSpec(
        label = stringResource(R.string.library_kind_movies),
        selected = kind == MediaKind.MOVIE,
        onClick = { onSelect(MediaKind.MOVIE) },
    ),
    FilterChipSpec(
        label = stringResource(R.string.library_kind_series),
        selected = kind == MediaKind.SERIES,
        onClick = { onSelect(MediaKind.SERIES) },
    ),
)

/**
 * Why the grid shows nothing.
 *
 * A grid emptied by a filter is not an empty library: the words differ, so the user knows whether
 * to relax the filters or to add something.
 */
@Composable
private fun MediaGridEmptyState(
    filtered: Boolean,
    emptyTitleRes: Int,
    emptyDescRes: Int,
    emptyIcon: ImageVector,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (filtered) {
        LibraryEmptyState(
            title = stringResource(R.string.library_empty_filtered_title),
            description = stringResource(R.string.library_empty_filtered_desc),
            actionLabel = stringResource(R.string.library_empty_filtered_action),
            onAction = onClearFilters,
            icon = Icons.Filled.Folder,
            modifier = modifier,
        )
    } else {
        LibraryEmptyState(
            title = stringResource(emptyTitleRes),
            description = stringResource(emptyDescRes),
            icon = emptyIcon,
            modifier = modifier,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun RatedTab(
    state: LibraryUiState,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onClearFilters: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val rated = remember(state.rated, state.ratingFilter, state.ratingSort) { state.visibleRated }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = CARD_MIN_WIDTH),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabInset,
        ),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
            LibraryFilterBar(
                chips = RatingFilter.entries.map { filter ->
                    FilterChipSpec(
                        label = stringResource(filter.labelRes()),
                        selected = state.ratingFilter == filter,
                        onClick = { onFilterSelect(filter) },
                    )
                },
                sortOptions = RatingSort.entries.map { stringResource(it.labelRes()) },
                selectedSort = RatingSort.entries.indexOf(state.ratingSort),
                onSortSelect = { index -> onSortSelect(RatingSort.entries[index]) },
            )
        }
        if (rated.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                if (state.filteredRatedEmpty) {
                    LibraryEmptyState(
                        title = stringResource(R.string.library_empty_filtered_title),
                        description = stringResource(R.string.library_empty_filtered_desc),
                        actionLabel = stringResource(R.string.library_empty_filtered_action),
                        onAction = onClearFilters,
                        icon = Icons.Filled.Star,
                    )
                } else {
                    LibraryEmptyState(
                        title = stringResource(R.string.library_empty_rated_title),
                        description = stringResource(R.string.library_empty_rated_desc),
                        icon = Icons.Filled.Star,
                    )
                }
            }
        } else {
            items(rated, key = { entry -> entry.key }) { entry ->
                TvLibraryCard(entry = entry, onClick = { onMediaClick(entry.toSummary()) })
            }
        }
    }
}

/**
 * A list tile in the hub grid: a cover mosaic above a solid footer that carries the name, the
 * item count and the menu. The menu never sits over the artwork, so its contrast is guaranteed in
 * both themes and the name is always readable.
 */
@Composable
internal fun ListCard(
    list: CustomList,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HubTile(
        name = list.name,
        onClick = onClick,
        // A smart list's count comes from its rules, so the tile states it the same way a plain
        // list does: the number is live, never a placeholder.
        subtitle = if (list.isSmart) {
            stringResource(R.string.library_smart_tile_subtitle, itemsCount(list.itemCount))
        } else {
            itemsCount(list.itemCount)
        },
        menuLabel = stringResource(R.string.library_list_actions, list.name),
        modifier = modifier,
        menu = { onDismiss ->
            ListMenuItems(
                onDismiss = onDismiss,
                onEdit = onEdit,
                onMove = onMove,
                onDelete = onDelete,
            )
        },
    ) {
        ListCover(list = list, modifier = Modifier.fillMaxSize())
    }
}

/** The actions of a list tile; the tile owns the button that opens them. */
@Composable
internal fun ListMenuItems(
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.library_list_rename)) },
            onClick = {
                onDismiss()
                onEdit()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.library_move_to_folder)) },
            onClick = {
                onDismiss()
                onMove()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.library_list_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}

/**
 * The tile's backdrop: the list's own cover art.
 *
 * A custom cover wins and fills the tile alone; otherwise the first four item covers make a
 * mosaic, exactly like a folder does, so a list reads as a board of its own instead of one
 * borrowed poster (docs/LISTS_REFERENCE_PROJECTS.md §3.2). A list that owns no image at all falls
 * back to its initial letter.
 */
@Composable
private fun ListCover(list: CustomList, modifier: Modifier = Modifier) {
    // One poster per list: the cover the user set, the one they pinned, or the list's own first
    // item. A collage belongs to a folder — it is what tells four lists apart from one list.
    val cover = list.effectiveCoverPath?.takeIf { it.isNotBlank() }
    if (cover != null) {
        ListItemImage(path = cover, contentDescription = list.name, modifier = modifier)
    } else {
        ListFallbackCover(list = list, modifier = modifier)
    }
}

/** The tile's backdrop when the list owns no image at all: its initial letter. */
@Composable
private fun ListFallbackCover(list: CustomList, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = list.name.take(1),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Confirmation shown before a list (and its items) is deleted; names the list to delete. */
@Composable
internal fun DeleteListDialog(
    listName: String,
    isSmart: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_list_delete_title)) },
        // A smart list owns no items, so promising to delete them would be a lie.
        text = {
            Text(
                text = stringResource(
                    if (isSmart) {
                        R.string.library_smart_delete_text
                    } else {
                        R.string.library_list_delete_text
                    },
                    listName,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) { Text(text = stringResource(R.string.library_delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

/** 2:3 posters stay legible at 3 columns on a 393dp phone and at 6+ on a tablet. */
private val CARD_MIN_WIDTH = 104.dp
