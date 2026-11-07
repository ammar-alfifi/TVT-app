@file:Suppress("TooManyFunctions") // one cohesive screen: header, rail, pinned lists and the hub.

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.LibraryUiState
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * The library screen: one surface for the continue-watching rail, the three pinned lists and the
 * user's own lists.
 *
 * Layout decisions that matter:
 * - the pinned lists are rows that open the same rich list surface as a custom list, instead of
 *   five competing tabs — the user sees their library material, not a navigation bar;
 * - the rail stays in the library because it is actionable content, not history;
 * - the hub keeps its own scroll, search and folder navigation;
 * - every surface keeps bottom space for the navigation bar so the last row stays reachable.
 */
@Suppress("LongParameterList", "LongMethod") // one shell: app bar, rail, pinned rows and the hub.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    state: LibraryUiState,
    snackbarHostState: SnackbarHostState,
    onContinueWatchingToggle: () -> Unit,
    onContinueWatchingDismiss: (ContinueWatchingShow) -> Unit,
    onContinueWatchingUndo: (Long) -> Unit,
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
    val scope = rememberCoroutineScope()
    val continueDismissedMessage = stringResource(R.string.library_continue_dismissed)
    val continueUndoLabel = stringResource(R.string.library_continue_undo)

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LibraryTopBar(
                stats = state.stats,
                canExport = state.lists.isNotEmpty(),
                onImportClick = onImportClick,
                onExportWebBackup = onExportWebBackup,
            )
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
                    PinnedListsSection(
                        stats = state.stats,
                        onOpen = onPinnedListClick,
                        modifier = Modifier.padding(top = LibrarySpacing.Item),
                    )
                    ListsHubTab(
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
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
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
 * The three pinned lists as rows: icon, name, live count and a chevron.
 *
 * They read as the first level of the same thing the hub holds — the same names and counts the
 * old section bar carried, now opening the rich list surface instead of a grid tab.
 */
@Composable
private fun PinnedListsSection(
    stats: LibraryStats,
    onOpen: (PinnedListKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        PinnedListRow(
            kind = PinnedListKind.WATCHLIST,
            nameRes = R.string.library_tab_watchlist,
            count = stats.watchlist,
            icon = Icons.Filled.Bookmark,
            onOpen = onOpen,
        )
        PinnedListRow(
            kind = PinnedListKind.WATCHED,
            nameRes = R.string.library_tab_watched,
            count = stats.watched,
            icon = Icons.Filled.CheckCircle,
            onOpen = onOpen,
        )
        PinnedListRow(
            kind = PinnedListKind.RATED,
            nameRes = R.string.library_tab_rated,
            // One place holds both halves, so the counter names both; the screen then splits
            // them into «الأفلام والمسلسلات» and «الحلقات».
            count = stats.rated + stats.ratedEpisodes,
            icon = Icons.Filled.Star,
            onOpen = onOpen,
        )
    }
}

@Composable
private fun PinnedListRow(
    kind: PinnedListKind,
    nameRes: Int,
    count: Int,
    icon: ImageVector,
    onOpen: (PinnedListKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(nameRes)
    val description = stringResource(R.string.library_tab_count_desc, name, count)
    Surface(
        onClick = { onOpen(kind) },
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LibrarySpacing.Section,
                vertical = LibrarySpacing.Item,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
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
