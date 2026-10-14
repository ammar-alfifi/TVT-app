@file:Suppress("TooManyFunctions") // one cohesive screen: stats, tabs, grids and the lists manager.

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.feature.library.LibraryTab
import com.alfifi.tvtracker.feature.library.LibraryUiState
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatingFilter
import com.alfifi.tvtracker.feature.library.RatingSort

/** The library screen: header stats, the four tabs and their content. */
@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    state: LibraryUiState,
    snackbarHostState: SnackbarHostState,
    onTabSelect: (LibraryTab) -> Unit,
    onKindSelect: (MediaKind) -> Unit,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onCreateList: () -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onDuplicateList: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(title = { Text(text = stringResource(R.string.library_title)) })
                PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
                    LibraryTab.entries.forEach { tab ->
                        Tab(
                            selected = state.tab == tab,
                            onClick = { onTabSelect(tab) },
                            text = { Text(text = stringResource(tab.labelRes())) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (state.tab == LibraryTab.LISTS) {
                ExtendedFloatingActionButton(
                    onClick = onCreateList,
                    icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
                    text = { Text(text = stringResource(R.string.library_new_list)) },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            LibraryStatsRow(stats = state.stats)
            LibraryTabContent(
                state = state,
                onKindSelect = onKindSelect,
                onFilterSelect = onFilterSelect,
                onSortSelect = onSortSelect,
                onMediaClick = onMediaClick,
                onListClick = onListClick,
                onEditList = onEditList,
                onDeleteList = onDeleteList,
                onDuplicateList = onDuplicateList,
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun LibraryTabContent(
    state: LibraryUiState,
    onKindSelect: (MediaKind) -> Unit,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onDuplicateList: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state.tab) {
            LibraryTab.WATCHLIST -> KindGrid(
                entries = state.watchlist,
                kind = state.kind,
                onKindSelect = onKindSelect,
                emptyTitleRes = R.string.library_empty_watchlist_title,
                emptyDescRes = R.string.library_empty_watchlist_desc,
                onMediaClick = onMediaClick,
            )

            LibraryTab.WATCHED -> KindGrid(
                entries = state.watched,
                kind = state.kind,
                onKindSelect = onKindSelect,
                emptyTitleRes = R.string.library_empty_watched_title,
                emptyDescRes = R.string.library_empty_watched_desc,
                onMediaClick = onMediaClick,
            )

            LibraryTab.RATED -> RatedTab(
                state = state,
                onFilterSelect = onFilterSelect,
                onSortSelect = onSortSelect,
                onMediaClick = onMediaClick,
            )

            LibraryTab.LISTS -> ListsTab(
                lists = state.lists,
                onListClick = onListClick,
                onEditList = onEditList,
                onDeleteList = onDeleteList,
                onDuplicateList = onDuplicateList,
            )
        }
    }
}

@Composable
internal fun LibraryTab.labelRes(): Int = when (this) {
    LibraryTab.WATCHLIST -> R.string.library_tab_watchlist
    LibraryTab.WATCHED -> R.string.library_tab_watched
    LibraryTab.RATED -> R.string.library_tab_rated
    LibraryTab.LISTS -> R.string.library_tab_lists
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
private fun LibraryStatsRow(stats: LibraryStats, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            StatCard(icon = Icons.Filled.CheckCircle, value = stats.watched, labelRes = R.string.library_stat_watched)
        }
        item {
            StatCard(icon = Icons.Filled.Bookmark, value = stats.watchlist, labelRes = R.string.library_stat_watchlist)
        }
        item {
            StatCard(icon = Icons.Filled.Favorite, value = stats.liked, labelRes = R.string.library_stat_liked)
        }
        item {
            StatCard(icon = Icons.Filled.Star, value = stats.rated, labelRes = R.string.library_stat_rated)
        }
        item {
            StatCard(
                icon = Icons.Filled.PlayCircle,
                value = stats.watchedEpisodes,
                labelRes = R.string.library_stat_episodes,
            )
        }
        item {
            StatCard(
                icon = Icons.Filled.DoneAll,
                value = stats.completedSeasons,
                labelRes = R.string.library_stat_seasons,
            )
        }
    }
}

@Composable
private fun StatCard(
    icon: ImageVector,
    value: Int,
    labelRes: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.width(STAT_CARD_WIDTH),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun KindGrid(
    entries: List<LibraryEntry>,
    kind: MediaKind,
    onKindSelect: (MediaKind) -> Unit,
    emptyTitleRes: Int,
    emptyDescRes: Int,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        KindFilterRow(kind = kind, onKindSelect = onKindSelect)
        if (entries.isEmpty()) {
            TvStateSection(
                title = stringResource(emptyTitleRes),
                description = stringResource(emptyDescRes),
            )
        } else {
            EntryGrid(entries = entries, onMediaClick = onMediaClick)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindFilterRow(
    kind: MediaKind,
    onKindSelect: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        SegmentedButton(
            selected = kind == MediaKind.MOVIE,
            onClick = { onKindSelect(MediaKind.MOVIE) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = KIND_COUNT),
            label = { Text(text = stringResource(R.string.library_kind_movies)) },
        )
        SegmentedButton(
            selected = kind == MediaKind.SERIES,
            onClick = { onKindSelect(MediaKind.SERIES) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = KIND_COUNT),
            label = { Text(text = stringResource(R.string.library_kind_series)) },
        )
    }
}

@Composable
private fun RatedTab(
    state: LibraryUiState,
    onFilterSelect: (RatingFilter) -> Unit,
    onSortSelect: (RatingSort) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(RatingFilter.entries.toList(), key = { it.name }) { filter ->
                FilterChip(
                    selected = state.ratingFilter == filter,
                    onClick = { onFilterSelect(filter) },
                    label = { Text(text = stringResource(filter.labelRes())) },
                )
            }
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(RatingSort.entries.toList(), key = { it.name }) { sort ->
                FilterChip(
                    selected = state.ratingSort == sort,
                    onClick = { onSortSelect(sort) },
                    label = { Text(text = stringResource(sort.labelRes())) },
                )
            }
        }
        val rated = state.visibleRated
        if (rated.isEmpty()) {
            TvStateSection(
                title = stringResource(R.string.library_empty_rated_title),
                description = stringResource(R.string.library_empty_rated_desc),
            )
        } else {
            EntryGrid(entries = rated, onMediaClick = onMediaClick)
        }
    }
}

@Composable
private fun EntryGrid(
    entries: List<LibraryEntry>,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(entries, key = { entry -> entry.key }) { entry ->
                TvLibraryCard(entry = entry, onClick = { onMediaClick(entry.toSummary()) })
            }
        }
    }
}

@Composable
private fun ListsTab(
    lists: List<CustomList>,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onDuplicateList: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (lists.isEmpty()) {
            TvStateSection(
                title = stringResource(R.string.library_empty_lists_title),
                description = stringResource(R.string.library_empty_lists_desc),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(lists, key = { list -> list.id }) { list ->
                    ListCard(
                        list = list,
                        onClick = { onListClick(list.id) },
                        onEdit = { onEditList(list.id) },
                        onDelete = { onDeleteList(list.id) },
                        onDuplicate = { onDuplicateList(list.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ListCard(
    list: CustomList,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ListCover(list = list)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = list.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                list.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.library_list_items, list.itemCount),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            ListMenu(
                onEdit = onEdit,
                onDuplicate = onDuplicate,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
private fun ListMenu(
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.library_list_actions),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_list_rename)) },
                onClick = {
                    menuOpen = false
                    onEdit()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_list_duplicate)) },
                onClick = {
                    menuOpen = false
                    onDuplicate()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_list_delete)) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun ListCover(list: CustomList, modifier: Modifier = Modifier) {
    val cover = list.coverUrl
    Box(
        modifier = modifier
            .size(COVER_SIZE)
            .clip(RoundedCornerShape(12.dp)),
    ) {
        if (!cover.isNullOrBlank()) {
            TvRemoteImage(
                url = cover,
                contentDescription = list.name,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = list.name.take(1),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** Confirmation shown before a list (and its items) is deleted. */
@Composable
internal fun DeleteListDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_list_delete_title)) },
        text = { Text(text = stringResource(R.string.library_list_delete_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.library_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

private fun columnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> COLUMNS_MEDIUM
    else -> COLUMNS_EXPANDED
}

private val STAT_CARD_WIDTH = 108.dp
private val COVER_SIZE = 56.dp
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val COLUMNS_COMPACT = 3
private const val COLUMNS_MEDIUM = 5
private const val COLUMNS_EXPANDED = 7
private const val KIND_COUNT = 2
