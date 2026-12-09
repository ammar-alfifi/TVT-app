@file:Suppress("TooManyFunctions") // one screen: its hero, its shelves, its menu and the list tile.

package com.alfifi.tvtracker.feature.library.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.LibraryUiState
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * The library screen: a hero with the user's live counters, the continue-watching rail, the three
 * shelves (watchlist, watched, ratings) and the lists board — all inside one scroll.
 *
 * Layout decisions that matter:
 * - the header is the app's tab-root header — a bold title with one line of facts under it — so
 *   the screen opens with its numbers without spending a card on them;
 * - the three shelves are a row of `Card`s, the same container every other card on the app uses;
 * - every surface keeps bottom space for the navigation bar so the last tile stays reachable.
 */
@Composable
internal fun LibraryContent(
    state: LibraryUiState,
    snackbarHostState: SnackbarHostState,
    onContinueWatchingToggle: () -> Unit,
    onContinueWatchingDismiss: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndo: (Long) -> Unit,
    onContinueWatchingMarkNext: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndoMark: () -> Unit,
    onPinnedListClick: (PinnedListKind) -> Unit,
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
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val contentModifier = Modifier
            .padding(padding)
            .fillMaxSize()
        when {
            state.loadError -> LibraryErrorState(onRetry = onRetry, modifier = contentModifier)
            // Until the lists have been read once, the board cannot say the library is empty: the
            // reading itself is what the spinner is for (F7).
            (!state.listsLoaded) || (state.loading && state.isEmptyLibrary) ->
                LibraryLoadingState(modifier = contentModifier)
            else -> LibraryBoard(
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
                listsLoaded = state.listsLoaded,
                modifier = contentModifier,
                rootHeader = {
                    LibraryRootHeader(
                        state = state,
                        snackbarHostState = snackbarHostState,
                        onContinueWatchingToggle = onContinueWatchingToggle,
                        onContinueWatchingDismiss = onContinueWatchingDismiss,
                        onContinueWatchingUndo = onContinueWatchingUndo,
                        onContinueWatchingMarkNext = onContinueWatchingMarkNext,
                        onContinueWatchingUndoMark = onContinueWatchingUndoMark,
                        onPinnedListClick = onPinnedListClick,
                        onMediaClick = onMediaClick,
                        onImportClick = onImportClick,
                        onExportWebBackup = onExportWebBackup,
                    )
                },
            )
        }
    }
}

/**
 * Everything above the lists on the root level: the hero, the rail and the shelves.
 *
 * It is one surface because all three scroll away together; the board below owns the tiles and
 * the folder navigation, so a deep level is not pushed down by the root's own blocks.
 */
@Composable
private fun LibraryRootHeader(
    state: LibraryUiState,
    snackbarHostState: SnackbarHostState,
    onContinueWatchingToggle: () -> Unit,
    onContinueWatchingDismiss: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndo: (Long) -> Unit,
    onContinueWatchingMarkNext: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndoMark: () -> Unit,
    onPinnedListClick: (PinnedListKind) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onImportClick: () -> Unit,
    onExportWebBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val dismissedMessage = stringResource(R.string.library_continue_dismissed)
    val markedMessage = stringResource(R.string.library_continue_marked_next)
    val undoLabel = stringResource(R.string.library_continue_undo)

    Column(modifier = modifier.fillMaxWidth()) {
        LibraryHeader(
            stats = state.stats,
            canExport = state.lists.isNotEmpty(),
            onImportClick = onImportClick,
            onExportWebBackup = onExportWebBackup,
            modifier = Modifier.padding(bottom = TvSpacing.xs),
        )
        if (state.continueWatching.isNotEmpty()) {
            ContinueWatchingRail(
                shows = state.continueWatching,
                collapsed = state.continueWatchingCollapsed,
                onToggle = onContinueWatchingToggle,
                onDismissShow = { show ->
                    onContinueWatchingDismiss(show)
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = dismissedMessage,
                            actionLabel = undoLabel,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            onContinueWatchingUndo(show.mediaId)
                        }
                    }
                },
                onMediaClick = onMediaClick,
                onMarkNext = { show ->
                    onContinueWatchingMarkNext(show)
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = markedMessage,
                            actionLabel = undoLabel,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            onContinueWatchingUndoMark()
                        }
                    }
                },
                spoilerProtectedIds = state.spoilerProtectedIds,
                modifier = Modifier.padding(top = HERO_GAP),
            )
        }
        ShelvesRow(
            stats = state.stats,
            onOpen = onPinnedListClick,
            modifier = Modifier.padding(top = HERO_GAP),
        )
    }
}

/**
 * The screen header, the same shape every other tab root uses: a bold title, one quiet line of
 * facts under it, and the screen's own actions at the end of the row.
 *
 * The counters are the same line they have always been, so the screen opens with its numbers
 * without spending a whole card on them.
 */
@Composable
private fun LibraryHeader(
    stats: LibraryStats,
    canExport: Boolean,
    onImportClick: () -> Unit,
    onExportWebBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = TvSpacing.md, end = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LibraryStatsSummary(stats)
        }
        LibraryOverflowMenu(
            canExport = canExport,
            onImport = onImportClick,
            onExportAll = onExportWebBackup,
        )
    }
}

/**
 * The library-wide counters, folded into the subtitle as one quiet line: likes, watched episodes
 * and completed seasons, each only when it is not zero.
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
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * The three shelves as a row of count cards: watchlist, watched and ratings.
 *
 * Each card is the shelf itself — the tap opens the same rich list surface a custom list does —
 * so the number is the label and the label is the number, instead of a row that repeated both.
 */
@Composable
private fun ShelvesRow(
    stats: LibraryStats,
    onOpen: (PinnedListKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SHELF_GAP),
    ) {
        ShelfCard(
            kind = PinnedListKind.WATCHLIST,
            name = stringResource(R.string.library_tab_watchlist),
            count = stats.watchlist,
            icon = Icons.Filled.Bookmark,
            onOpen = onOpen,
            modifier = Modifier.weight(1f),
        )
        ShelfCard(
            kind = PinnedListKind.WATCHED,
            name = stringResource(R.string.library_tab_watched),
            // Watched episodes are the bulk of what a series viewer marks; counting only the
            // titles reported a number the user could not reconcile with their own history.
            count = stats.watched,
            icon = Icons.Filled.CheckCircle,
            onOpen = onOpen,
            modifier = Modifier.weight(1f),
        )
        ShelfCard(
            kind = PinnedListKind.RATED,
            // One place holds both halves, so the counter names both; the screen then splits
            // them into «الأفلام والمسلسلات» and «الحلقات».
            name = stringResource(R.string.library_tab_rated),
            count = stats.rated + stats.ratedEpisodes,
            icon = Icons.Filled.Star,
            onOpen = onOpen,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * One shelf: a card in the app's own card language — the default `Card` surface, its glyph, its
 * count and its name — with no bespoke tint or gradient of its own.
 */
@Composable
private fun ShelfCard(
    kind: PinnedListKind,
    name: String,
    count: Int,
    icon: ImageVector,
    onOpen: (PinnedListKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.library_tab_count_desc, name, count)
    TvCard(
        onClick = { onOpen(kind) },
        modifier = modifier
            .heightIn(min = SHELF_HEIGHT)
            .semantics { contentDescription = description },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = TvSpacing.sm, horizontal = TvSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SHELF_ICON_SIZE),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Two lines rather than one: «قائمة الانتظار» is 15 characters, and at
                    // fontScale 2.0 a third of the row is narrower than the word «الانتظار».
                    // docs/DESIGN_SYSTEM.md §7 — a control's label wraps, it is never abbreviated.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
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

/**
 * The compact ordering menu: a chip that names the active order and opens the list of orders.
 *
 * The description is passed in because the library and the lists board sort different things, and
 * a screen reader should hear which one this chip belongs to.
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
            // The same height as the search field beside it: a shorter chip on the same line
            // read as a control that did not belong to the field.
            modifier = Modifier.heightIn(min = FieldHeight),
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

/**
 * A list tile on the board: the list's own cover art, its name and its count over a scrim.
 *
 * A smart list's count comes from its rules, so the tile states it the same way a plain list does:
 * the number is live, never a placeholder.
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
        subtitle = when {
            list.kind is CustomListKind.Smart ->
                stringResource(R.string.library_smart_tile_subtitle, itemsCount(list.itemCount))

            // A definition the app could not read is a fact the tile must state: without it the
            // list looked like an ordinary empty one and only the rules editor could explain it.
            list.kind is CustomListKind.NeedsRepair ->
                stringResource(R.string.library_smart_needs_repair_subtitle)

            else -> itemsCount(list.itemCount)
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
 * A custom cover wins and fills the tile alone; otherwise the first item's poster, then the list's
 * initial letter on a tinted wash. A collage belongs to a folder — it is what tells four lists
 * apart from one list.
 */
@Composable
private fun ListCover(list: CustomList, modifier: Modifier = Modifier) {
    val cover = list.effectiveCoverPath?.takeIf { it.isNotBlank() }
    if (cover != null) {
        ListItemImage(path = cover, contentDescription = list.name, modifier = modifier)
    } else {
        ListFallbackCover(list = list, modifier = modifier)
    }
}

/** The tile's backdrop when the list owns no image at all: its initial letter on a flat surface. */
@Composable
private fun ListFallbackCover(list: CustomList, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = list.name.firstCodePointOrPlaceholder(),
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
    smartList: Boolean,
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
                    if (smartList) {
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

/** Air between the header, the rail and the shelves: they are separate blocks, not one list. */
private val HERO_GAP = 16.dp
private val SHELF_GAP = TvSpacing.xs
private val SHELF_HEIGHT = 96.dp
private val SHELF_ICON_SIZE = 18.dp
