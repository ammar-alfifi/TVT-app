@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.ui.component.ListItemImage
import com.alfifi.tvtracker.core.ui.component.RatingFeedbackSheet
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.AndroidSmartListNameFormatter
import com.alfifi.tvtracker.feature.library.CatalogState
import com.alfifi.tvtracker.feature.library.CustomListDetailUiState
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.SmartListNameSource
import kotlinx.coroutines.delay

/**
 * One custom list: its collapsing header, its items and the toolbar that sorts, filters, selects
 * and reorders them.
 *
 * Explicit states: loading, read failure (retry), a deleted list, an empty list, a filter that
 * matches nothing and a search with no matches are six different screens — never one generic empty
 * message. Adding items is the primary action of the screen, so it lives in a floating button
 * within thumb reach instead of one more glyph in the app bar.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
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
    onRestoreTarget: (SmartListTarget) -> Unit,
    onRestoreEveryTarget: () -> Unit,
    onAddItems: () -> Unit,
    onShare: () -> Unit,
    onRevokeLiveLink: () -> Unit,
    onEdit: () -> Unit,
    onSortModeChange: (ListSortMode) -> Unit,
    onTypeFilterChange: (ListTypeFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onStartSelection: () -> Unit,
    onToggleSelection: (ListItem) -> Unit,
    onSelectAll: (Set<String>) -> Unit,
    onClearSelection: () -> Unit,
    onDelete: () -> Unit,
    onToggleReorderMode: () -> Unit,
    onEnrichMore: () -> Unit,
    onLoadMore: () -> Unit,
    onLoadMoreFromCatalog: () -> Unit,
    onRetry: () -> Unit,
    onRepair: () -> Unit,
    onSavePersonal: (ListItem, Double?, Boolean, String?) -> Unit,
    onRatingDismiss: () -> Unit,
    onShareDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }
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
        smart = state.smartDefinition != null,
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
    // After ع3 the drawn rows themselves are the search's answer: a smart list searched in SQL.
    val shownKeys = remember(state.shownItems) { state.shownItems.map { item -> item.key }.toSet() }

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
                    // A smart list stores no rows; its export is a snapshot of its answer (D-D).
                    onShare = onShare,
                    onEdit = onEdit,
                    // A hidden work is a fact of this list only; the count is the whole remedy.
                    onRestoreEveryTarget = onRestoreEveryTarget.takeIf { state.hiddenCount > 0 },
                    onManageTargets = { hiddenOpen = true }.takeIf { state.hiddenCount > 0 },
                    hiddenCount = state.hiddenCount,
                    editLabelRes = if (state.smartDefinition != null) {
                        R.string.library_smart_edit_title
                    } else {
                        R.string.library_list_rename
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = {
                if (state.selectionMode) {
                    SelectionActionBar(
                        selectedCount = state.selectedCount,
                        onSelectAll = { onSelectAll(shownKeys) },
                        onDelete = onDelete,
                        deleteIsHide = state.smartDefinition != null,
                        onClearSelection = onClearSelection,
                    )
                }
            },
            floatingActionButton = {
                // An empty list already offers «إضافة عناصر» in its empty state; a second copy
                // floating over it is two primary actions for the same job.
                val ready = !state.missing && !state.loadError && !state.selectionMode &&
                    !modes.reorderMode && state.items.isNotEmpty() && state.smartDefinition == null
                if (!searchOpen && ready) {
                    val addLabel = stringResource(R.string.library_add_items_title)
                    ExtendedFloatingActionButton(
                        onClick = onAddItems,
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.PlaylistAdd,
                                contentDescription = null,
                            )
                        },
                        text = { Text(text = addLabel) },
                        modifier = Modifier.semantics { contentDescription = addLabel },
                    )
                }
            },
        ) { padding ->
            ListScreenBody(
                state = state,
                modes = modes,
                callbacks = callbacks,
                header = header,
                query = state.query,
                listState = listState,
                searchOpen = searchOpen,
                onQueryChange = onQueryChange,
                onOpenSearch = { searchOpen = true },
                onCloseSearch = {
                    searchOpen = false
                    onQueryChange("")
                },
                onClearSearch = {
                    onQueryChange("")
                    searchOpen = false
                },
                onSortModeChange = onSortModeChange,
                onTypeFilterChange = onTypeFilterChange,
                onStartSelection = onStartSelection,
                onToggleReorderMode = onToggleReorderMode,
                onMove = onMove,
                onAddItems = onAddItems,
                onEnrichMore = onEnrichMore,
                onLoadMore = onLoadMore,
                onLoadMoreFromCatalog = onLoadMoreFromCatalog,
                onRetry = onRetry,
                onRepair = onRepair,
                onBack = onBack,
                // The empty state's «استعادة الكل» is the same action the overflow menu offers;
                // only a smart list with hidden rows can see it.
                onRestoreEveryTarget = onRestoreEveryTarget.takeIf { state.hiddenCount > 0 },
                modifier = Modifier.padding(padding),
            )
        }

        ListOverlays(
            state = state,
            onSavePersonal = onSavePersonal,
            onRatingDismiss = onRatingDismiss,
            onShareDismiss = onShareDismiss,
            onRevokeLiveLink = onRevokeLiveLink,
        )

        if (hiddenOpen) {
            HiddenTargetsDialog(
                targets = state.hidden,
                onRestoreTarget = onRestoreTarget,
                onRestoreEveryTarget = {
                    hiddenOpen = false
                    onRestoreEveryTarget()
                },
                onDismiss = { hiddenOpen = false },
            )
        }
    }
}

/** The rating sheet and the export dialog, which float above the list. */
@Composable
private fun ListOverlays(
    state: CustomListDetailUiState,
    onSavePersonal: (ListItem, Double?, Boolean, String?) -> Unit,
    onRatingDismiss: () -> Unit,
    onShareDismiss: () -> Unit,
    onRevokeLiveLink: () -> Unit,
) {
    state.ratingTarget?.let { target ->
        RatingFeedbackSheet(
            initialRating = target.personalRating,
            initialLiked = target.isLiked,
            initialReview = target.review,
            stateKey = target.key,
            title = target.displayTitle(),
            onDismiss = onRatingDismiss,
            onSave = { rating, liked, review -> onSavePersonal(target, rating, liked, review) },
        )
    }

    val shareListName = state.shareListName
    if (shareListName != null) {
        LiveListLinkDialog(
            listName = shareListName,
            liveLink = state.shareLiveLink,
            pending = state.sharePending,
            revoking = state.shareRevoking,
            revoked = state.shareRevoked,
            failed = state.shareFailed,
            onDismiss = onShareDismiss,
            onRevokeLiveLink = onRevokeLiveLink,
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
    onLoadMore: () -> Unit,
    onLoadMoreFromCatalog: () -> Unit,
    onRetry: () -> Unit,
    onRepair: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRestoreEveryTarget: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // A definition the reader could not understand: the list opens empty, so the reason and
        // the way to the rule editor must be said before anything else on the screen.
        if (state.needsRepair && !state.loadError && !state.missing) {
            RepairBanner(onRepair = onRepair)
        }
        // A selection is a mode: the rows own the taps, and sort/filter/view do not apply to the
        // picks. The bottom action bar and the count in the app bar are the whole chrome of it.
        //
        // A search that matches nothing empties the window, and hiding the bar with it left the
        // field — and the only way to clear it — gone: the screen looked broken until it was left
        // and reopened (F4). The bar stays as long as there is a query to see or a search to close.
        if (toolbarApplies(state, query, searchOpen)) {
            ListToolbar(
                state = state,
                modes = modes,
                query = state.query,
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
        // A failed fetch is a note, not a screen: the works on the device are still the answer.
        if (state.catalogState == CatalogState.FAILED) {
            Text(
                text = stringResource(R.string.library_smart_catalog_failed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvSpacing.md),
            )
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
            state.loading -> DelayedLoading()
            // The list is known but its rows are not: painting «فارغة» here flashed an empty state
            // over a full list for a frame.
            !state.itemsLoaded -> DelayedLoading()
            // A smart list still fetching its first batch (catalog or imported snapshots) is not
            // an empty result yet: show loading rather than «لا شيء يطابق الشروط» over zero rows.
            state.isWaitingForFirstSmartBatch() -> DelayedLoading()
            else -> ListContent(
                state = state,
                modes = modes,
                callbacks = callbacks,
                header = header,
                query = state.query,
                listState = listState,
                onClearSearch = onClearSearch,
                onMove = onMove,
                onAddItems = onAddItems,
                onLoadMore = onLoadMore,
                onLoadMoreFromCatalog = onLoadMoreFromCatalog,
                onRestoreAll = onRestoreEveryTarget,
            )
        }
    }
}

/** True while a smart list is still fetching/enriching its first batch of rows. */
private fun CustomListDetailUiState.isWaitingForFirstSmartBatch(): Boolean =
    smartDefinition != null &&
        items.isEmpty() &&
        (pendingEnrichment > 0 || catalogState == CatalogState.LOADING)

/**
 * Why a list holds no rows: nothing yet, every match hidden, or a definition that cannot be read.
 *
 * Three different facts, three different sentences — «خفّف الشروط» would be a lie when the rules
 * did match and the rows were hidden by hand (F6).
 */
@Composable
private fun EmptyRowsState(
    state: CustomListDetailUiState,
    query: String,
    onAddItems: () -> Unit,
    onClearSearch: () -> Unit,
    onCatalogMore: () -> Unit,
    onRestoreAll: (() -> Unit)?,
) {
    val hidden = state.smartDefinition != null && state.hiddenCount > 0
    when {
        // A search that matched nothing is not the rules' fault: a smart list searches in SQL, so
        // its window — and not the `filtered` branch below — is what empties (F4).
        query.isNotBlank() -> LibraryEmptyState(
            title = stringResource(R.string.library_list_empty_search_title),
            description = stringResource(R.string.library_list_empty_search_desc),
            actionLabel = stringResource(R.string.library_list_search_clear),
            onAction = onClearSearch,
        )

        hidden -> LibraryEmptyState(
            title = stringResource(R.string.library_smart_all_hidden_title),
            description = stringResource(R.string.library_smart_all_hidden_desc),
            actionLabel = stringResource(R.string.library_smart_restore_all),
            onAction = onRestoreAll,
        )

        state.smartDefinition != null -> when (state.catalogState) {
            CatalogState.LOADING -> LibraryEmptyState(
                title = stringResource(R.string.library_smart_empty_title),
                description = stringResource(R.string.library_smart_catalog_loading),
            )

            CatalogState.IDLE -> LibraryEmptyState(
                // The device's catalog has one page; more of the same rules may exist on TMDB.
                title = stringResource(R.string.library_smart_empty_title),
                description = stringResource(R.string.library_smart_empty_desc),
                actionLabel = stringResource(R.string.library_smart_catalog_more),
                onAction = onCatalogMore,
            )

            CatalogState.FAILED -> LibraryEmptyState(
                title = stringResource(R.string.library_smart_catalog_failed),
                description = stringResource(R.string.library_smart_empty_desc),
                actionLabel = stringResource(R.string.library_smart_catalog_retry),
                onAction = onCatalogMore,
            )

            else -> LibraryEmptyState(
                // Nothing to add: a smart list fills itself once its rules match something.
                title = stringResource(R.string.library_smart_empty_title),
                description = stringResource(R.string.library_smart_empty_desc),
            )
        }

        else -> LibraryEmptyState(
            title = stringResource(R.string.library_list_empty_title),
            description = stringResource(R.string.library_list_empty_desc),
            actionLabel = stringResource(R.string.library_list_empty_action),
            onAction = onAddItems,
        )
    }
}

/**
 * The list itself, or the reason why it is not there.
 *
 * An empty list, a filter that matches nothing and a search that matches nothing are three
 * different messages: the first one invites adding items, the other two invite changing the
 * filter or the word.
 */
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
    onLoadMore: () -> Unit,
    onLoadMoreFromCatalog: () -> Unit,
    modifier: Modifier = Modifier,
    onRestoreAll: (() -> Unit)? = null,
) {
    val visible = remember(state.items, state.sortMode, state.typeFilter) { state.visibleItems }
    // A smart list already searched in SQL over all of its results; filtering again would hide
    // nothing true and would re-scan the window for every keystroke.
    val filtered = remember(visible, query, state.smartDefinition) { state.shownItems }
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
                EmptyRowsState(
                    state = state,
                    query = query,
                    onAddItems = onAddItems,
                    onClearSearch = onClearSearch,
                    onCatalogMore = onLoadMoreFromCatalog,
                    onRestoreAll = onRestoreAll,
                )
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

            else -> ReorderableItemList(
                items = filtered,
                modes = modes,
                callbacks = callbacks,
                onMove = moveFiltered,
                listState = listState,
                header = { ListHeader(data = header) },
                footer = listFooter(state, onLoadMore, onLoadMoreFromCatalog),
            )
        }
    }
}

/**
 * The footer action of a smart list: the next local window when it holds more rows, otherwise
 * the catalog's next page (or its retry). A plain list never reaches it.
 */
private fun listFooter(
    state: CustomListDetailUiState,
    onLoadMore: () -> Unit,
    onLoadMoreFromCatalog: () -> Unit,
): (@Composable () -> Unit)? = when {
    state.canLoadMore -> {
        { LoadMoreFooter(onLoadMore = onLoadMore) }
    }

    state.catalogState == CatalogState.IDLE -> {
        { CatalogFooter(R.string.library_smart_catalog_more, onLoadMoreFromCatalog) }
    }

    state.catalogState == CatalogState.FAILED -> {
        { CatalogFooter(R.string.library_smart_catalog_retry, onLoadMoreFromCatalog) }
    }

    else -> null
}

/** The end of a page: one more window of the list's results. */
@Composable
private fun CatalogFooter(labelRes: Int, onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(
            onClick = onLoadMore,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(labelRes))
        }
    }
}

@Composable
private fun LoadMoreFooter(onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(
            onClick = onLoadMore,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.library_smart_load_more))
        }
    }
}

/**
 * The body of an empty list.
 *
 * The header above it is tall (a cover, a name, a description and the rules chip), so a short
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
    // Counting the window is the one expensive part of this line; it changes with the rows only.
    val (seasons, episodes) = remember(
        state.items,
        state.shownItems,
        state.totalCount,
        state.typeFilter,
        state.query,
    ) {
        if (state.searching) {
            state.shownItems.count { it.itemType == ListItemType.SEASON } to
                state.shownItems.count { it.itemType == ListItemType.EPISODE }
        } else {
            state.seasonCount to state.episodeCount
        }
    }
    // The rows are still on their way: a count of zero here would be a guess, not a fact.
    if (!state.itemsLoaded) return ""
    return if (state.selectionMode) {
        pluralStringResource(
            R.plurals.library_list_selected_count,
            state.selectedCount,
            state.selectedCount,
        )
    } else if (state.catalogCountCalculating) {
        stringResource(R.string.library_smart_count_calculating)
    } else {
        // While searching, the header counts the matches on screen; a smart list's totalCount is
        // already the SQL match total, a manual list's shownItems is the filtered set.
        val count = if (state.searching && state.smartDefinition == null) {
            state.shownItems.size
        } else {
            state.totalCount
        }
        listOfNotNull(
            itemsCount(count),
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
    onShare: (() -> Unit)?,
    onEdit: () -> Unit,
    onRestoreEveryTarget: (() -> Unit)?,
    onManageTargets: (() -> Unit)?,
    hiddenCount: Int,
    editLabelRes: Int,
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
            ListActionsMenu(
                title = title,
                menuOpen = menuOpen,
                onOpen = { menuOpen = true },
                onDismiss = { menuOpen = false },
                onEdit = onEdit,
                onShare = onShare,
                onRestoreEveryTarget = onRestoreEveryTarget,
                onManageTargets = onManageTargets,
                hiddenCount = hiddenCount,
                editLabelRes = editLabelRes,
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
    onShare: (() -> Unit)?,
    onRestoreEveryTarget: (() -> Unit)?,
    onManageTargets: (() -> Unit)?,
    hiddenCount: Int,
    editLabelRes: Int,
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
                text = { Text(text = stringResource(editLabelRes)) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onEdit()
                },
            )
            if (onShare != null) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.library_export)) },
                    leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                    onClick = {
                        onDismiss()
                        onShare()
                    },
                )
            }
            if (onRestoreEveryTarget != null && onManageTargets != null) {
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
                        onManageTargets()
                    },
                )
            }
        }
    }
}

/**
 * Whether the toolbar has anything to act on.
 *
 * A query keeps it even with no rows, so the field that would clear the query is still there.
 */
private fun toolbarApplies(
    state: CustomListDetailUiState,
    query: String,
    searchOpen: Boolean,
): Boolean = !state.loading && !state.selectionMode &&
    (state.items.isNotEmpty() || query.isNotBlank() || searchOpen)

/**
 * The content toolbar: one row that holds every view control.
 *
 * Search, filter, sort, view and select sit in one bar; reorder is an entry in the sort menu and
 * replaces the bar with its own instruction while it is active. Two stacked rows of icons made the
 * eye choose between controls that all act on the same items.
 */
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
            .padding(horizontal = TvSpacing.md)
            .padding(bottom = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
                    query = state.query,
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
            // The order is a view setting for both kinds, but only a manual list may be reordered
            // by hand; a smart list's rows always come from its query.
            SortMenuButton(
                sortMode = state.sortMode,
                onSortModeChange = onSortModeChange,
                canReorder = modes.reorderEnabled,
                onToggleReorder = onToggleReorderMode,
                smartList = modes.smart,
                publicRatingAvailable = state.smartDefinition?.scope?.supportsImdb ?: true,
            )
            // The rules already choose the kinds; a second filter bar would only be able to
            // contradict the count on the hub tile, and rows cannot be selected or added by hand.
            if (!modes.smart) {
                FilterMenuButton(
                    items = state.items,
                    typeFilter = state.typeFilter,
                    onTypeFilterChange = onTypeFilterChange,
                )
            }
            // Selecting is how a smart list hides several rows at once; only the kind filter
            // would be a second way to contradict the rules, so it stays out.
            IconButton(onClick = onStartSelection) {
                Icon(
                    imageVector = Icons.Filled.Checklist,
                    contentDescription = stringResource(R.string.library_list_select_start),
                )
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
            modifier = Modifier.padding(start = TvSpacing.sm, end = TvSpacing.xxs),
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
    // Shown whenever more than the trivial set exists — and always while a filter is active:
    // if the last movie leaves a movie-filtered list, the menu must stay reachable to clear
    // the filter, or the list is trapped empty with no way out.
    if (available.size <= 2 && typeFilter == ListTypeFilter.ALL) return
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

/**
 * The sort menu: the user's own order, the name, the date they added the item, their rating,
 * the public rating and the year. The active one carries a mark, so the current order is readable
 * without opening it.
 *
 * Reorder lives here because it is the one action that only means something under the user's own
 * order: the entry appears exactly when a drag would not be thrown away by the active sort.
 */
@Composable
private fun SortMenuButton(
    sortMode: ListSortMode,
    onSortModeChange: (ListSortMode) -> Unit,
    canReorder: Boolean,
    onToggleReorder: () -> Unit,
    smartList: Boolean,
    publicRatingAvailable: Boolean,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.Sort,
                contentDescription = stringResource(R.string.library_list_sort_menu),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            ListSortMode.entries
                .filterNot { it == if (smartList) ListSortMode.MANUAL else ListSortMode.RELEVANCE }
                .filterNot { it == ListSortMode.PUBLIC_RATING && !publicRatingAvailable }
                .forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(text = stringResource(mode.labelRes())) },
                        leadingIcon = { SortMark(active = mode == sortMode) },
                        onClick = {
                            menuOpen = false
                            onSortModeChange(mode)
                        },
                    )
                }
            if (canReorder) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.library_list_reorder_start)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.SwapVert, contentDescription = null)
                    },
                    onClick = {
                        menuOpen = false
                        onToggleReorder()
                    },
                )
            }
        }
    }
}

/** The check of the active sort; the empty space keeps the labels aligned with it. */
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
    deleteIsHide: Boolean,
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
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
                // A rule-owned row cannot be deleted; the same gesture hides the picks instead,
                // and the wording says which of the two the button does.
                Text(
                    text = stringResource(
                        if (deleteIsHide) {
                            R.string.library_smart_hide_selected
                        } else {
                            R.string.library_list_delete_selected
                        },
                        selectedCount,
                    ),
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
    /** A smart list's rules as one line, so the header can say why each work is here. */
    val rules: String? = null,
)

/**
 * The header's facts for [state]: the list's own cover, the kinds it holds and, for a smart list,
 * the rules that put each work in it and where those works come from.
 */
@Composable
private fun listHeaderData(state: CustomListDetailUiState): ListHeaderData {
    val definition = state.smartDefinition
    return ListHeaderData(
        name = state.list?.name.orEmpty(),
        description = state.list?.description,
        updatedAt = state.list?.updatedAt ?: 0L,
        cover = state.list?.effectiveCoverPath,
        rules = definition?.let { smartRulesSummary(it, state) },
    )
}

/**
 * A smart list's rules as one line («لم أشاهدها · أفلام · 2000–2016 · IMDb ≥ 8»).
 *
 * Read from the same formatter the editor suggests names with, so a rule the user added can never
 * be missing here: the header and the suggested name are one implementation (ع2, الحقيقة 13).
 */
@Composable
private fun smartRulesSummary(
    definition: SmartListDefinition,
    state: CustomListDetailUiState,
): String {
    val context = LocalContext.current
    // The genres' names are the app's own table (localized by id); the list's and the show's names
    // come from the screen's own flows. Everything else is the formatter's words.
    // A handful of ids, resolved from the app's own table: cheaper than a remember per keystroke.
    val genreLabels = definition.conditions.genreIds.sorted().mapNotNull { id ->
        genreLabel(id, "").takeIf { it.isNotBlank() }?.let { name -> id to name }
    }.toMap()
    // A «حلقات مسلسل» rule names a show the rows already carry: an episode row knows its show's
    // title, so the header reads «حلقات …» without a fetch of its own.
    val showId = definition.conditions.showId
    val showTitles = remember(showId, state.showTitle) {
        val title = state.showTitle
        if (showId != null && title != null) mapOf(showId to title) else emptyMap()
    }
    val sort = state.sortMode.toSmartSort() ?: SmartListSort.RELEVANCE
    val source = remember(genreLabels, state.listNames, showTitles, sort) {
        SmartListNameSource(
            genreLabels = genreLabels,
            listNames = state.listNames,
            showTitles = showTitles,
            sort = sort,
        )
    }
    val formatter = remember(context) { AndroidSmartListNameFormatter(context) }
    return formatter.suggested(definition, source)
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
            .padding(horizontal = TvSpacing.md)
            .padding(bottom = TvSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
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
            ListHeaderRuleChip(rules = data.rules)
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
        }
    }
}

/**
 * The works this list is hiding, each with its own way back.
 *
 * The identity stays the full target key, but the row shows the title/image snapshot captured
 * when it was hidden; older/restored keys without one fall back to a localized label instead of
 * exposing the raw storage key.
 */
@Composable
private fun HiddenTargetsDialog(
    targets: List<SmartListHiddenTarget>,
    onRestoreTarget: (SmartListTarget) -> Unit,
    onRestoreEveryTarget: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_smart_hidden_title, targets.size)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = HIDDEN_LIST_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                targets.forEach { hidden ->
                    HiddenTargetRow(
                        hidden = hidden,
                        onRestoreTarget = onRestoreTarget,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRestoreEveryTarget,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_smart_restore_all))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_list_select_exit))
            }
        },
    )
}

@Composable
private fun HiddenTargetRow(
    hidden: SmartListHiddenTarget,
    onRestoreTarget: (SmartListTarget) -> Unit,
) {
    val title = hidden.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.library_smart_hidden_unknown)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ListItemImage(
            path = hidden.imagePath,
            contentDescription = title,
            modifier = Modifier
                .width(HIDDEN_TARGET_IMAGE_WIDTH)
                .height(HIDDEN_TARGET_IMAGE_HEIGHT)
                .clip(MaterialTheme.shapes.small),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { onRestoreTarget(hidden.target) },
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.library_smart_restore_one))
        }
    }
}

private val HIDDEN_LIST_MAX_HEIGHT = 320.dp
private val HIDDEN_TARGET_IMAGE_WIDTH = 36.dp
private val HIDDEN_TARGET_IMAGE_HEIGHT = 54.dp

/**
 * The «تحتاج إصلاح» line of a definition that was not read, with the one action that fixes it.
 *
 * It is a banner rather than an empty state: the editor can prefill what the payload got right, so
 * the list is repairable — the screen only had no way to say so.
 */
@Composable
private fun RepairBanner(onRepair: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md)
            .padding(bottom = TvSpacing.xs),
    ) {
        Row(
            modifier = Modifier.padding(start = TvSpacing.sm, end = TvSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Text(
                text = stringResource(R.string.library_smart_repair_warning),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRepair,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_smart_repair_action))
            }
        }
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
            modifier = Modifier.padding(top = TvSpacing.xxs),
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
private fun DelayedLoading(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADER_DELAY_MS)
        visible = true
    }
    if (visible) LibraryRowsSkeleton(modifier = modifier)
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
            .padding(horizontal = TvSpacing.md)
            .padding(bottom = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = pluralStringResource(R.plurals.library_enrich_pending, pending, pending),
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
