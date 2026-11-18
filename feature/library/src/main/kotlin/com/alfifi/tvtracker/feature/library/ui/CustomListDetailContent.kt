@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.PosterPlaceholder
import com.alfifi.tvtracker.core.ui.component.RatingFeedbackSheet
import com.alfifi.tvtracker.feature.library.CustomListDetailUiState
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * One custom list: its collapsing header, its items and the toolbar that sorts, filters, selects
 * and reorders them.
 *
 * Explicit states: loading, read failure (retry), a deleted list, an empty list, a filter that
 * matches nothing and a search with no matches are six different screens — never one generic empty
 * message. Adding items is the primary action of the screen, so it lives in a floating button
 * within thumb reach instead of one more glyph in the app bar.
 */
@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomListDetailContent(
    state: CustomListDetailUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (ListItem) -> Unit,
    onItemClick: (ListItem) -> Unit,
    onRate: (ListItem) -> Unit,
    onLike: (ListItem) -> Unit,
    onEditImages: (ListItem) -> Unit,
    onToggleCover: (ListItem) -> Unit,
    onHideItem: (ListItem) -> Unit,
    onUnhideAll: () -> Unit,
    onAddItems: () -> Unit,
    onExport: () -> Unit,
    onEdit: () -> Unit,
    onViewModeToggle: () -> Unit,
    onSortModeChange: (ListSortMode) -> Unit,
    onTypeFilterChange: (ListTypeFilter) -> Unit,
    onStartSelection: () -> Unit,
    onToggleSelection: (ListItem) -> Unit,
    onSelectAll: (Set<String>) -> Unit,
    onClearSelection: () -> Unit,
    onDelete: () -> Unit,
    onToggleReorderMode: () -> Unit,
    onEnrichMore: () -> Unit,
    onRetry: () -> Unit,
    onSavePersonal: (ListItem, Double?, Boolean, String?) -> Unit,
    onRatingDismiss: () -> Unit,
    onExportDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val modes = ListModes(
        selectionMode = state.selectionMode,
        selectedKeys = state.selectedKeys,
        // Dragging only means something under the user's own order: under another sort a drop
        // would write a position that order throws away on the next read.
        reorderMode = state.reorderMode && state.isManualOrder,
        reorderEnabled = state.isManualOrder,
        coverKey = state.list
            ?.takeIf { list -> list.coverMode == ListCoverMode.ITEM }
            ?.coverItemKey,
        readOnly = state.isSmart,
    )
    val callbacks = ItemCallbacks(
        onItemClick = onItemClick,
        onRate = onRate,
        onLike = onLike,
        onRemove = onRemove,
        onEditImages = onEditImages,
        onToggleSelection = onToggleSelection,
        onLongPress = { item ->
            onStartSelection()
            onToggleSelection(item)
        },
        onToggleCover = onToggleCover,
        onHide = onHideItem,
    )
    val header = listHeaderData(state)

    // «تحديد الكل» used to pick every row of the list while the screen drew only the search hits,
    // so a tap on it under an active search armed a deletion of works the user could not see.
    val shownKeys = remember(state.items, state.sortMode, state.typeFilter, query) {
        state.visibleItems.filterByQuery(query).map { item -> item.key }.toSet()
    }

    // A mode is a place the user walked into: back leaves it before it leaves the screen.
    BackHandler(enabled = state.selectionMode || modes.reorderMode) {
        if (state.selectionMode) onClearSelection() else onToggleReorderMode()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CustomListTopBar(
                    title = state.list?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.library_list_title_fallback),
                    meta = listMeta(state),
                    onBack = onBack,
                    // A smart list stores no rows, so there is nothing to export.
                    onExport = onExport.takeUnless { state.isSmart },
                    onEdit = onEdit,
                    // A hidden work is a fact of this list only; the count is the whole remedy.
                    onUnhideAll = onUnhideAll.takeIf { state.hiddenCount > 0 },
                    hiddenCount = state.hiddenCount,
                    viewMode = state.list?.viewMode ?: ListViewMode.LIST,
                    onViewModeToggle = onViewModeToggle,
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = {
                if (state.selectionMode) {
                    SelectionActionBar(
                        selectedCount = state.selectedCount,
                        onSelectAll = { onSelectAll(shownKeys) },
                        onDelete = onDelete,
                        onClearSelection = onClearSelection,
                    )
                }
            },
            floatingActionButton = {
                // An empty list already offers «إضافة عناصر» in its empty state; a second copy
                // floating over it is two primary actions for the same job.
                val ready = !state.missing && !state.loadError && !state.selectionMode &&
                    !modes.reorderMode && state.items.isNotEmpty() && !state.isSmart
                if (!searchOpen && ready) {
                    ExtendedFloatingActionButton(
                        onClick = onAddItems,
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.PlaylistAdd,
                                contentDescription = null,
                            )
                        },
                        text = { Text(text = stringResource(R.string.library_add_items_title)) },
                    )
                }
            },
        ) { padding ->
            ListScreenBody(
                state = state,
                modes = modes,
                callbacks = callbacks,
                header = header,
                query = query,
                listState = listState,
                searchOpen = searchOpen,
                onQueryChange = { query = it },
                onOpenSearch = { searchOpen = true },
                onCloseSearch = {
                    searchOpen = false
                    query = ""
                },
                onClearSearch = {
                    query = ""
                    searchOpen = false
                },
                onSortModeChange = onSortModeChange,
                onTypeFilterChange = onTypeFilterChange,
                onStartSelection = onStartSelection,
                onToggleReorderMode = onToggleReorderMode,
                onMove = onMove,
                onAddItems = onAddItems,
                onEnrichMore = onEnrichMore,
                onRetry = onRetry,
                onBack = onBack,
                modifier = Modifier.padding(padding),
            )
        }

        ListOverlays(
            state = state,
            onSavePersonal = onSavePersonal,
            onRatingDismiss = onRatingDismiss,
            onExportDismiss = onExportDismiss,
        )
    }
}

/** The rating sheet and the export dialog, which float above the list. */
@Composable
private fun ListOverlays(
    state: CustomListDetailUiState,
    onSavePersonal: (ListItem, Double?, Boolean, String?) -> Unit,
    onRatingDismiss: () -> Unit,
    onExportDismiss: () -> Unit,
) {
    state.ratingTarget?.let { target ->
        RatingFeedbackSheet(
            initialRating = target.personalRating,
            initialLiked = target.isLiked,
            initialReview = target.review,
            stateKey = target.key,
            title = target.title,
            onDismiss = onRatingDismiss,
            onSave = { rating, liked, review -> onSavePersonal(target, rating, liked, review) },
        )
    }

    val export = state.export
    if (export != null) {
        ExportListDialog(
            export = export,
            onDismiss = onExportDismiss,
            webPayload = state.webPayload,
            shareLinkPayload = state.shareLinkPayload,
        )
    }
}

/**
 * The screen below the app bar: the toolbar, the enrichment banner and the list itself.
 *
 * The states that are not the list — loading, a failed read, a deleted list — live here too, so
 * that the screen never mixes a half-drawn list with a message about it.
 */
@Composable
private fun ListScreenBody(
    state: CustomListDetailUiState,
    modes: ListModes,
    callbacks: ItemCallbacks,
    header: ListHeaderData,
    query: String,
    listState: LazyListState,
    searchOpen: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onSortModeChange: (ListSortMode) -> Unit,
    onTypeFilterChange: (ListTypeFilter) -> Unit,
    onStartSelection: () -> Unit,
    onToggleReorderMode: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onAddItems: () -> Unit,
    onEnrichMore: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // A selection is a mode: the rows own the taps, and sort/filter/view do not apply to the
        // picks. The bottom action bar and the count in the app bar are the whole chrome of it.
        if (state.items.isNotEmpty() && !state.loading && !state.selectionMode) {
            ListToolbar(
                state = state,
                modes = modes,
                query = query,
                searchOpen = searchOpen,
                onQueryChange = onQueryChange,
                onOpenSearch = onOpenSearch,
                onCloseSearch = onCloseSearch,
                onSortModeChange = onSortModeChange,
                onTypeFilterChange = onTypeFilterChange,
                onStartSelection = onStartSelection,
                onToggleReorderMode = onToggleReorderMode,
            )
        }
        if (state.pendingEnrichment > 0) {
            EnrichmentBanner(pending = state.pendingEnrichment, onContinue = onEnrichMore)
        }
        when {
            state.loadError -> LibraryErrorState(onRetry = onRetry)
            // A deleted list never emits rows, so it must be answered before the rows are waited on.
            state.missing -> LibraryEmptyState(
                title = stringResource(R.string.library_list_delete_title),
                description = null,
                actionLabel = stringResource(R.string.library_hub_back),
                onAction = onBack,
            )
            state.loading -> DelayedLoading(label = stringResource(R.string.library_editor_loading))
            // The list is known but its rows are not: painting «فارغة» here flashed an empty state
            // over a full list for a frame.
            !state.itemsLoaded -> DelayedLoading(label = stringResource(R.string.library_editor_loading))
            else -> ListContent(
                state = state,
                modes = modes,
                callbacks = callbacks,
                header = header,
                query = query,
                listState = listState,
                onClearSearch = onClearSearch,
                onMove = onMove,
                onAddItems = onAddItems,
            )
        }
    }
}

/**
 * The list itself, or the reason why it is not there.
 *
 * An empty list, a filter that matches nothing and a search that matches nothing are three
 * different messages: the first one invites adding items, the other two invite changing the
 * filter or the word.
 */
@Suppress("LongMethod")
@Composable
private fun ListContent(
    state: CustomListDetailUiState,
    modes: ListModes,
    callbacks: ItemCallbacks,
    header: ListHeaderData,
    query: String,
    listState: LazyListState,
    onClearSearch: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onAddItems: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remember(state.items, state.sortMode, state.typeFilter) { state.visibleItems }
    val filtered = remember(visible, query) { visible.filterByQuery(query) }
    // Dragging indexes the filtered rows, but the database order is the full list: translate the
    // visible positions back to their real positions before persisting a move.
    val moveFiltered: (Int, Int) -> Unit = { from, to ->
        val source = filtered.getOrNull(from)?.let { row -> state.items.indexOfFirst { it.key == row.key } }
        val target = filtered.getOrNull(to)?.let { row -> state.items.indexOfFirst { it.key == row.key } }
        val sourceIndex = source?.takeIf { it >= 0 }
        val targetIndex = target?.takeIf { it >= 0 }
        if (sourceIndex != null && targetIndex != null) onMove(sourceIndex, targetIndex)
    }
    Column(modifier = modifier.fillMaxSize()) {
        when {
            state.items.isEmpty() -> EmptyListBody {
                ListHeader(data = header)
                if (state.isSmart) {
                    // Nothing to add: a smart list fills itself once its rules match something.
                    LibraryEmptyState(
                        title = stringResource(R.string.library_smart_empty_title),
                        description = stringResource(R.string.library_smart_empty_desc),
                    )
                } else {
                    LibraryEmptyState(
                        title = stringResource(R.string.library_list_empty_title),
                        description = stringResource(R.string.library_list_empty_desc),
                        actionLabel = stringResource(R.string.library_list_empty_action),
                        onAction = onAddItems,
                    )
                }
            }

            visible.isEmpty() -> EmptyListBody {
                ListHeader(data = header)
                LibraryEmptyState(
                    title = stringResource(R.string.library_list_filtered_empty_title),
                    description = stringResource(R.string.library_list_filtered_empty_desc),
                )
            }

            filtered.isEmpty() -> EmptyListBody {
                ListHeader(data = header)
                LibraryEmptyState(
                    title = stringResource(R.string.library_list_empty_search_title),
                    description = stringResource(R.string.library_list_empty_search_desc),
                    actionLabel = stringResource(R.string.library_list_search_clear),
                    onAction = onClearSearch,
                )
            }

            state.list?.viewMode == ListViewMode.CARDS &&
                !modes.selectionMode && !modes.reorderMode -> CardsBody(
                header = header,
                items = filtered,
                onItemClick = callbacks.onItemClick,
            )

            else -> ReorderableItemList(
                items = filtered,
                modes = modes,
                callbacks = callbacks,
                onMove = moveFiltered,
                listState = listState,
                header = { ListHeader(data = header) },
            )
        }
    }
}

/**
 * The body of an empty list.
 *
 * The header above it is tall (a cover, a name, a description and the kinds badge), so a short
 * screen or a 130% font scale can push the message out of reach. The empty state scrolls with it
 * instead of being clipped.
 */
@Composable
private fun EmptyListBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        content = content,
    )
}

/**
 * The title line under the list's name: how many items it holds, and — for a series list — how many
 * of them are seasons or episodes, which is the number that actually answers "how much is in here".
 *
 * In the selection mode the line counts the picks instead: that is the number the user is acting on.
 */
@Composable
private fun listMeta(state: CustomListDetailUiState): String {
    // The rows are still on their way: a count of zero here would be a guess, not a fact.
    if (!state.itemsLoaded) return ""
    return if (state.selectionMode) {
        stringResource(R.string.library_list_selected_count, state.selectedCount)
    } else {
        val seasons = state.items.count { it.itemType == ListItemType.SEASON }
        val episodes = state.items.count { it.itemType == ListItemType.EPISODE }
        listOfNotNull(
            itemsCount(state.items.size),
            if (seasons > 0) seasonsCount(seasons) else null,
            if (episodes > 0) episodesCount(episodes) else null,
        ).joinToString(META_SEPARATOR)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomListTopBar(
    title: String,
    meta: String,
    onBack: () -> Unit,
    onExport: (() -> Unit)?,
    onEdit: () -> Unit,
    onUnhideAll: (() -> Unit)?,
    hiddenCount: Int,
    viewMode: ListViewMode,
    onViewModeToggle: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        modifier = modifier,
        title = {
            Column {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.library_editor_back),
                )
            }
        },
        actions = {
            IconButton(onClick = onViewModeToggle) {
                when (viewMode) {
                    ListViewMode.LIST -> Icon(
                        imageVector = Icons.Filled.GridView,
                        contentDescription = stringResource(R.string.library_pinned_view_grid),
                    )

                    ListViewMode.CARDS -> Icon(
                        imageVector = Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = stringResource(R.string.library_pinned_view_rows),
                    )
                }
            }
            ListActionsMenu(
                title = title,
                menuOpen = menuOpen,
                onOpen = { menuOpen = true },
                onDismiss = { menuOpen = false },
                onEdit = onEdit,
                onExport = onExport,
                onUnhideAll = onUnhideAll,
                hiddenCount = hiddenCount,
            )
        },
        scrollBehavior = scrollBehavior,
    )
}

/** The list's overflow: rename always, export only where there are stored rows to export. */
@Composable
private fun ListActionsMenu(
    title: String,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onExport: (() -> Unit)?,
    onUnhideAll: (() -> Unit)?,
    hiddenCount: Int,
) {
    Box {
        IconButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.library_list_actions, title),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_list_rename)) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onEdit()
                },
            )
            if (onExport != null) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.library_export)) },
                    leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                    onClick = {
                        onDismiss()
                        onExport()
                    },
                )
            }
            if (onUnhideAll != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(
                                R.string.library_smart_restore_hidden,
                                itemsCount(hiddenCount),
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Visibility, contentDescription = null)
                    },
                    onClick = {
                        onDismiss()
                        onUnhideAll()
                    },
                )
            }
        }
    }
}

/**
 * The content toolbar: one row that holds every view control.
 *
 * Search, filter, sort, view and select sit in one bar; reorder is an entry in the sort menu and
 * replaces the bar with its own instruction while it is active. Two stacked rows of icons made the
 * eye choose between controls that all act on the same items.
 */
@Suppress("LongMethod")
@Composable
private fun ListToolbar(
    state: CustomListDetailUiState,
    modes: ListModes,
    query: String,
    searchOpen: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSortModeChange: (ListSortMode) -> Unit,
    onTypeFilterChange: (ListTypeFilter) -> Unit,
    onStartSelection: () -> Unit,
    onToggleReorderMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen)
            .padding(bottom = LibrarySpacing.Item),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        if (modes.reorderMode) {
            ReorderBar(
                hint = stringResource(R.string.library_list_reorder_hint),
                onDone = onToggleReorderMode,
                modifier = Modifier.weight(1f),
            )
        } else {
            if (searchOpen) {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onClose = onCloseSearch,
                    modifier = Modifier.weight(1f),
                )
            } else {
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.library_list_search_open),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
            // The rules already choose the kinds and the order; a second filter bar would only be
            // able to contradict the count on the hub tile.
            if (!modes.readOnly) {
                FilterMenuButton(
                    items = state.items,
                    typeFilter = state.typeFilter,
                    onTypeFilterChange = onTypeFilterChange,
                )
                // A smart list's order is the query's own: sorting would rewrite a view the rules
                // already fix, and there is no row to select or drag.
                // A bare icon never said which order was active; the shared chip names it, as on
                // the hub and the pinned lists. «ترتيبي» returns to the rows the user dragged.
                SortMenu(
                    options = ListSortMode.entries.map { stringResource(it.labelRes()) },
                    selectedIndex = ListSortMode.entries.indexOf(state.sortMode),
                    onSelect = { index -> onSortModeChange(ListSortMode.entries[index]) },
                    contentDescription = stringResource(R.string.library_list_sort_menu),
                )
                if (modes.reorderEnabled) {
                    IconButton(onClick = onToggleReorderMode) {
                        Icon(
                            imageVector = Icons.Filled.SwapVert,
                            contentDescription = stringResource(R.string.library_list_reorder_start),
                        )
                    }
                }
                IconButton(onClick = onStartSelection) {
                    Icon(
                        imageVector = Icons.Filled.Checklist,
                        contentDescription = stringResource(R.string.library_list_select_start),
                    )
                }
            }
        }
    }
}

/** The mode's own bar: the instruction and the way out, and nothing else. */
@Composable
private fun ReorderBar(
    hint: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(start = LibrarySpacing.Section, end = LibrarySpacing.Tight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDone,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_list_reorder_stop))
            }
        }
    }
}

/**
 * The kind filter as one menu.
 *
 * A strip of chips took a whole row for a choice most lists never change, and a list of one kind
 * showed a filter that could only match everything. The menu appears when the list holds more than
 * one kind; the icon turns primary while a filter is active.
 */
@Composable
private fun FilterMenuButton(
    items: List<ListItem>,
    typeFilter: ListTypeFilter,
    onTypeFilterChange: (ListTypeFilter) -> Unit,
) {
    val available = remember(items) { availableFilters(items) }
    if (available.size <= 2) return
    var menuOpen by remember { mutableStateOf(false) }
    val active = typeFilter != ListTypeFilter.ALL
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.FilterList,
                contentDescription = stringResource(R.string.library_list_filter_menu),
                tint = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    LocalContentColor.current
                },
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            available.forEach { filter ->
                DropdownMenuItem(
                    text = { Text(text = stringResource(filter.labelRes())) },
                    leadingIcon = { SortMark(active = filter == typeFilter) },
                    onClick = {
                        menuOpen = false
                        onTypeFilterChange(filter)
                    },
                )
            }
        }
    }
}

/** The check of the active choice; the empty space keeps the labels aligned with it. */
@Composable
private fun SortMark(active: Boolean) {
    if (active) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
    } else {
        Spacer(modifier = Modifier.size(24.dp))
    }
}

/**
 * The action bar of the selection mode.
 *
 * The deletion is immediate — the snackbar is what brings the items back — so the bar carries no
 * confirmation dialog.
 */
@Composable
private fun SelectionActionBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        // The app draws edge to edge, so the bar keeps itself clear of the navigation bar.
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            TextButton(
                onClick = onSelectAll,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_list_select_all))
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(
                onClick = onDelete,
                enabled = selectedCount > 0,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    text = stringResource(R.string.library_list_delete_selected, selectedCount),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            TextButton(
                onClick = onClearSelection,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_list_select_exit))
            }
        }
    }
}

/**
 * The header's own values.
 *
 * The header is drawn in three places — the two views and the empty states — so the values travel
 * as data rather than as a content slot that two branches would share.
 */
private data class ListHeaderData(
    val name: String,
    val description: String?,
    val updatedAt: Long,
    val cover: String?,
    val kinds: List<String>,
    /** A smart list's rules as one line, so the header can say why each work is here. */
    val rules: String? = null,
    /** Where a smart list's works come from, above the rules that narrow them. */
    val source: String? = null,
)

/**
 * The header's facts for [state]: the list's own cover, the kinds it holds and, for a smart list,
 * the rules that put each work in it and where those works come from.
 */
@Composable
private fun listHeaderData(state: CustomListDetailUiState): ListHeaderData {
    val rules = state.list?.rules
    return ListHeaderData(
        name = state.list?.name.orEmpty(),
        description = state.list?.description,
        updatedAt = state.list?.updatedAt ?: 0L,
        cover = state.list?.effectiveCoverPath,
        kinds = kindLabels(state.items),
        rules = rules?.let { smartRulesSummary(it) },
        source = rules?.let {
            stringResource(
                if (it.isWideOpen) {
                    R.string.library_smart_source_wide
                } else {
                    R.string.library_smart_source_rules
                },
            )
        },
    )
}

/**
 * A smart list's rules as one line («لم أشاهدها · 2000–2016 · IMDb ≥ 8»), read from the strings
 * rather than from the generated name: the name is the user's to edit, the rules are the facts.
 */
@Composable
private fun smartRulesSummary(rules: SmartListRules): String {
    val parts = listOfNotNull(
        smartStatusLabel(rules.status),
        smartKindLabel(rules.mediaType),
        smartYearLabel(rules),
    ) + listOfNotNull(
        rules.minImdbRating?.let {
            stringResource(R.string.library_smart_rule_imdb, SmartListRules.ratingText(it))
        },
        rules.minUserRating?.let {
            stringResource(R.string.library_smart_rule_mine, SmartListRules.ratingText(it))
        },
    )
    return parts.ifEmpty { listOf(stringResource(R.string.library_smart_status_any)) }
        .joinToString(SmartListRules.NAME_SEPARATOR)
}

@Composable
private fun smartStatusLabel(status: SmartListStatus): String? = when (status) {
    SmartListStatus.ANY -> null
    SmartListStatus.UNWATCHED -> stringResource(R.string.library_smart_status_unwatched)
    SmartListStatus.WATCHED -> stringResource(R.string.library_smart_status_watched)
    SmartListStatus.WATCHLIST -> stringResource(R.string.library_smart_status_watchlist)
    SmartListStatus.LIKED -> stringResource(R.string.library_smart_status_liked)
}

@Composable
private fun smartKindLabel(mediaType: String?): String? = when (mediaType) {
    SmartListRules.MEDIA_TYPE_MOVIE -> stringResource(R.string.library_smart_type_movie)
    SmartListRules.MEDIA_TYPE_TV -> stringResource(R.string.library_smart_type_tv)
    SmartListRules.MEDIA_TYPE_EPISODE -> stringResource(R.string.library_smart_type_episode)
    else -> null
}

@Composable
private fun smartYearLabel(rules: SmartListRules): String? {
    val years = rules.yearRange ?: return null
    return when {
        rules.yearFrom == null -> stringResource(R.string.library_smart_rule_years_to, years.last)
        rules.yearTo == null -> stringResource(R.string.library_smart_rule_years_from, years.first)
        years.first == years.last -> years.first.toString()
        else -> stringResource(R.string.library_smart_rule_years_range, years.first, years.last)
    }
}

/**
 * The list's own header: the cover, the description, the last update and the kinds it holds.
 *
 * The name and the counts are not repeated here: the app bar owns them, and drawing them twice
 * made the same list look like a card inside a screen that already had a title.
 */
@Composable
private fun ListHeader(
    data: ListHeaderData,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen)
            .padding(bottom = LibrarySpacing.Section),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ListHeaderCover(cover = data.cover, name = data.name)
        Column(modifier = Modifier.weight(1f)) {
            val text = data.description?.takeIf { it.isNotBlank() }
            if (text != null) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = DESCRIPTION_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val updated = formatDate(data.updatedAt)
            ListHeaderRules(rules = data.rules, source = data.source)
            if (updated != null) {
                Text(
                    text = stringResource(R.string.library_list_updated_at, updated),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (data.kinds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.padding(top = LibrarySpacing.Tight),
                ) {
                    Text(
                        text = stringResource(
                            R.string.library_list_types_badge,
                            data.kinds.joinToString(META_SEPARATOR),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * A smart list's explanation, under its description: the rules that admit a work, and the source
 * they are applied to. A plain list draws nothing here.
 */
@Composable
private fun ListHeaderRules(rules: String?, source: String?) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ListHeaderRuleChip(rules = rules)
        ListHeaderRuleSource(source = source)
    }
}

/** The rules themselves, as one chip: the reason each work is in the list. */
@Composable
private fun ListHeaderRuleChip(rules: String?) {
    if (rules != null) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.padding(top = LibrarySpacing.Tight),
        ) {
            Text(
                text = stringResource(R.string.library_smart_rules_line, rules),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** Where the works come from, under the rule chip. */
@Composable
private fun ListHeaderRuleSource(source: String?) {
    if (source != null) {
        Text(
            text = stringResource(R.string.library_smart_source_line, source),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * The list's own cover: one poster, framed like the tile it came from.
 *
 * A folder is the only thing that shows four covers — a list is one poster, and drawing four here
 * made the same list look like two different things depending on where it was drawn.
 */
@Composable
private fun ListHeaderCover(cover: String?, name: String) {
    Box(
        modifier = Modifier
            .size(HEADER_COVER_SIZE)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (cover.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Filled.PlaylistAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            ListItemImage(
                path = cover,
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_list_search_close),
                )
            }
        },
        placeholder = { Text(text = stringResource(R.string.library_list_search_hint)) },
        shape = MaterialTheme.shapes.large,
        modifier = modifier.focusRequester(focusRequester),
    )
}

/**
 * The list's first read is a single Room query, so a spinner would flash for a frame or two and
 * read as the app being slow. It appears only when the read really is slow.
 */
@Composable
private fun DelayedLoading(label: String, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADER_DELAY_MS)
        visible = true
    }
    if (visible) LibraryLoadingState(label = label, modifier = modifier)
}

/**
 * Imported lists arrive as keys, so their snapshots are fetched in batches. The banner says how many
 * cards are still blank, shows that work is happening and never blocks the rest of the list.
 */
@Composable
private fun EnrichmentBanner(pending: Int, onContinue: () -> Unit) {
    // One slim line, not a card: the rows below it are already painted, so the banner only has to
    // say how many cards are still blank — a full-width progress card read as «the list is busy».
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen)
            .padding(bottom = LibrarySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(R.string.library_enrich_pending, pending),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onContinue,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.library_enrich_more))
        }
    }
}

private const val DESCRIPTION_MAX_LINES = 3
private const val META_SEPARATOR = " · "

/** Long enough that a normal Room read never shows a spinner, short enough to still explain a wait. */
private const val LOADER_DELAY_MS = 250L
private val HEADER_COVER_SIZE = 96.dp

/** The list header above its cards: the same header the rows draw, then the grid. */
@Composable
private fun CardsBody(
    header: ListHeaderData,
    items: List<ListItem>,
    onItemClick: (ListItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ListHeader(data = header)
        ListItemGrid(items = items, onItemClick = onItemClick, modifier = Modifier.weight(1f))
    }
}

/**
 * The web's `cards` view: one poster per work, in an adaptive grid. The same list, the same order
 * and the same tap as the rows — only the shape changes, so the two modes can never disagree about
 * what the list contains.
 */
@Composable
private fun ListItemGrid(
    items: List<ListItem>,
    onItemClick: (ListItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 140.dp),
        state = gridState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabInset,
        ),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        items(items, key = { it.key }) { item -> ListItemCard(item = item, onClick = { onItemClick(item) }) }
    }
}

/** A card keeps the poster, the title under it and the personal score the web shows on its card. */
@Suppress("LongMethod")
@Composable
private fun ListItemCard(
    item: ListItem,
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
            val poster = item.effectiveImagePath
            if (poster != null) {
                val ref = parseListItemKey(item.itemKey)
                CoilAsyncPoster(
                    path = poster,
                    contentDescription = item.title,
                    mediaType = when (ref) {
                        is ListItemRef.Movie -> "movie"
                        is ListItemRef.Series,
                        is ListItemRef.Season,
                        is ListItemRef.Episode -> "tv"
                        else -> null
                    },
                    mediaId = when (ref) {
                        is ListItemRef.Movie -> ref.mediaId
                        is ListItemRef.Series -> ref.mediaId
                        is ListItemRef.Season -> ref.showId
                        is ListItemRef.Episode -> ref.showId
                        else -> null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PosterPlaceholder(title = item.title, modifier = Modifier.fillMaxSize())
            }
            val rating = item.personalRating
            if (rating != null && rating > 0.0) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "★ %.1f", rating),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
