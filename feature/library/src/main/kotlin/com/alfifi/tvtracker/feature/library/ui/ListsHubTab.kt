@file:Suppress("TooManyFunctions") // one screen: the header, the tabs, the toolbar, the tiles and the hub's dialogs.

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListsHubNode
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * The lists hub: a grid of cover tiles you walk *into*.
 *
 * Navigation is explicit — a breadcrumb trail plus a back button at the top of the board — because
 * folders nest arbitrarily deep and a single "back" tile is not enough to know where you are.
 * Creating a folder or a list never requires scrolling to the end of a 100-tile grid: both actions
 * sit in that same top cell.
 *
 * That cell also carries the search/sort toolbar. It scrolls with the tiles like the filter row of
 * every other library section, so the grid is the only pinned element on the screen and a long
 * level gets the whole viewport once the header slides away.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun ListsHubTab(
    hub: ListsHubNode,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onCreateFolder: (String, Long?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onMoveList: (Long, Long?) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditSmartList: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Survives rotation and process death: walking back to the root after a rotation was a bug.
    var currentFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    // The query filters while the user types: there is no submit button and nothing is stored.
    var query by rememberSaveable { mutableStateOf("") }
    // A temporary order over the user's own arrangement — it is never written back, so the hub
    // always returns to the order the user built.
    var sort by rememberSaveable { mutableStateOf(HubSort.MANUAL) }

    val path = remember(hub, currentFolderId) { pathTo(hub, currentFolderId) }
    // A folder that was deleted while open falls back to the root instead of showing nothing.
    val node = path.lastOrNull() ?: hub
    val openFolderId = node.folder?.id

    var newFolderParent by remember { mutableStateOf<FolderTarget?>(null) }
    var renamingFolder by remember { mutableStateOf<ListFolder?>(null) }
    var deletingFolder by remember { mutableStateOf<ListFolder?>(null) }
    var movingList by remember { mutableStateOf<CustomList?>(null) }
    // «قائمة جديدة» is a question now: a plain list the user fills, or a smart list the rules fill.
    var choosingListKind by remember { mutableStateOf(false) }

    val folders = remember(node) { node.childFolders.filter { it.folder != null } }
    val parentFolderId = path.getOrNull(path.lastIndex - 1)?.folder?.id

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    // A new level starts at its top: the trail and toolbar scroll with the board now, so keeping
    // the previous offset would open a folder with the very controls it needs already off-screen.
    fun navigateTo(folderId: Long?) {
        currentFolderId = folderId
        scope.launch { gridState.scrollToItem(0) }
    }

    val visibleLists = remember(node.lists, query, sort) {
        node.lists.filter { it.name.matchesSearch(query) }.sortedWith(listComparator(sort))
    }
    val visibleFolders = remember(folders, query, sort) {
        folders.filter { it.folder?.name.orEmpty().matchesSearch(query) }
            .sortedWith(folderComparator(sort))
    }

    // Walking out of a folder is a back step, not a jump to another bottom-bar root.
    BackHandler(enabled = currentFolderId != null) { navigateTo(parentFolderId) }

    HubGrid(
        folders = visibleFolders,
        lists = visibleLists,
        searching = query.isNotBlank(),
        gridState = gridState,
        onOpenFolder = { navigateTo(it) },
        onCreateChildFolder = { newFolderParent = FolderTarget(it) },
        onRenameFolder = { renamingFolder = it },
        onDeleteFolder = { deletingFolder = it },
        onListClick = onListClick,
        // A smart list is edited through its rules, a plain one through its name and cover.
        onEditList = { listId ->
            val smart = node.lists.firstOrNull { it.id == listId }?.isSmart == true
            if (smart) onEditSmartList(listId) else onEditList(listId)
        },
        onDeleteList = onDeleteList,
        onMoveList = { movingList = it },
        modifier = modifier,
        // The trail, the create buttons and the search/sort toolbar are the first cell of the
        // board, so the whole level — controls included — scrolls as one surface.
        header = {
            HubHeader(
                path = path,
                listsInLevel = node.lists.size,
                foldersInLevel = folders.size,
                onNavigate = { navigateTo(it) },
                onCreateFolder = { newFolderParent = FolderTarget(openFolderId) },
                onCreateList = { choosingListKind = true },
            )
            HubToolbar(
                query = query,
                onQueryChange = { query = it },
                sort = sort,
                onSortSelect = { sort = it },
            )
        },
    )

    val siblingNames = remember(hub, newFolderParent, renamingFolder) {
        val parentId = newFolderParent?.parentId
        nodeAt(hub, parentId)?.childFolders?.mapNotNull { it.folder?.name }.orEmpty()
    }
    if (choosingListKind) {
        NewListChoiceDialog(
            onDismiss = { choosingListKind = false },
            onPickPlain = {
                choosingListKind = false
                onCreateList()
            },
            onPickSmart = {
                choosingListKind = false
                onCreateSmartList()
            },
        )
    }

    FolderNameDialog(
        target = newFolderParent,
        existingNames = siblingNames,
        onDismiss = { newFolderParent = null },
        onConfirm = { name, parentId ->
            newFolderParent = null
            onCreateFolder(name, parentId)
        },
    )

    renamingFolder?.let { folder ->
        val siblings = remember(hub, folder) {
            nodeAt(hub, folder.parentId)?.childFolders
                ?.mapNotNull { it.folder }
                ?.filter { it.id != folder.id }
                ?.map { it.name }
                .orEmpty()
        }
        FolderNameDialog(
            target = FolderTarget(folder.parentId, initialName = folder.name, id = folder.id),
            existingNames = siblings,
            onDismiss = { renamingFolder = null },
            onConfirm = { name, _ ->
                renamingFolder = null
                onRenameFolder(folder.id, name)
            },
        )
    }

    deletingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            title = { Text(text = stringResource(R.string.library_folder_delete_title)) },
            text = { Text(text = stringResource(R.string.library_folder_delete_text, folder.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingFolder = null
                        onDeleteFolder(folder.id)
                    },
                ) { Text(text = stringResource(R.string.library_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) {
                    Text(text = stringResource(R.string.library_cancel))
                }
            },
        )
    }

    movingList?.let { list ->
        MoveToListDialog(
            list = list,
            folders = flattenFolders(hub),
            onDismiss = { movingList = null },
            onConfirm = { folderId ->
                movingList = null
                onMoveList(list.id, folderId)
            },
        )
    }
}

/** The orders the hub offers on top of the arrangement the user built. */
private enum class HubSort { MANUAL, NEWEST, NAME }

/**
 * The hub's toolbar: one row that filters the level while the user types, and one menu that
 * reorders it.
 *
 * The search field is always on screen — hiding it behind an icon costs a tap before the user can
 * even start typing, and "find my list" is the first thought of anyone who opens a hub. The sort
 * menu names the order it is currently in, so the grid is never silently reordered.
 */
@Composable
private fun HubToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    sort: HubSort,
    onSortSelect: (HubSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = LibrarySpacing.Item),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(R.string.library_hub_search_hint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.library_hub_search_open),
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = stringResource(R.string.library_hub_search_close),
                        )
                    }
                }
            },
            textStyle = MaterialTheme.typography.bodyMedium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
        )
        SortMenu(
            options = HubSort.entries.map { stringResource(it.labelRes()) },
            selectedIndex = HubSort.entries.indexOf(sort),
            onSelect = { onSortSelect(HubSort.entries[it]) },
            contentDescription = stringResource(R.string.library_hub_sort_menu),
        )
    }
}

@Composable
private fun HubSort.labelRes(): Int = when (this) {
    HubSort.MANUAL -> R.string.library_hub_sort_manual
    HubSort.NEWEST -> R.string.library_hub_sort_newest
    HubSort.NAME -> R.string.library_hub_sort_name
}

/**
 * One board for the level: its folders, then its lists.
 *
 * Folders come first because they are the doors of the level — a level with thirty folders would
 * otherwise bury the lists the user came for — and both halves follow the order picked in the
 * toolbar. The tile itself says which is which: a folder carries four covers and a badge, a list
 * carries the single poster it owns.
 */
@Suppress("LongParameterList")
@Composable
private fun HubGrid(
    folders: List<ListsHubNode>,
    lists: List<CustomList>,
    searching: Boolean,
    gridState: LazyGridState,
    onOpenFolder: (Long) -> Unit,
    onCreateChildFolder: (Long) -> Unit,
    onRenameFolder: (ListFolder) -> Unit,
    onDeleteFolder: (ListFolder) -> Unit,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onMoveList: (CustomList) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = TILE_MIN_WIDTH),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabInset,
        ),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
    ) {
        item(key = "hub-header", span = { GridItemSpan(maxLineSpan) }) {
            Column { header() }
        }
        items(folders, key = { "folder-${it.folder?.id}" }) { child ->
            val folder = child.folder ?: return@items
            FolderTile(
                folder = folder,
                childFolders = child.childFolders.size,
                lists = child.lists.size,
                previews = child.lists.take(PREVIEW_COUNT).mapNotNull { it.effectiveCoverPath },
                onClick = { onOpenFolder(folder.id) },
                onCreateChild = { onCreateChildFolder(folder.id) },
                onRename = { onRenameFolder(folder) },
                onDelete = { onDeleteFolder(folder) },
            )
        }
        items(lists, key = { "list-${it.id}" }) { list ->
            ListCard(
                list = list,
                onClick = { onListClick(list.id) },
                onEdit = { onEditList(list.id) },
                onDelete = { onDeleteList(list.id) },
                onMove = { onMoveList(list) },
            )
        }
        if (folders.isEmpty() && lists.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                HubEmptyState(searching = searching)
            }
        }
    }
}

/**
 * The empty state of the level.
 *
 * A search that matches nothing must not look like an empty library: the two states carry
 * different words, so the user knows whether to create something or to retype the query. The
 * creation buttons sit in the header above, so neither state repeats them.
 */
@Composable
private fun HubEmptyState(searching: Boolean, modifier: Modifier = Modifier) {
    LibraryEmptyState(
        title = stringResource(
            if (searching) R.string.library_hub_search_empty_title else R.string.library_hub_empty_title,
        ),
        description = stringResource(
            if (searching) R.string.library_hub_search_empty_desc else R.string.library_hub_empty_desc,
        ),
        icon = if (searching) Icons.Filled.Search else Icons.Filled.PlaylistAdd,
        modifier = modifier,
    )
}

/**
 * Breadcrumbs, a one-line summary of the current level and the two creation actions.
 *
 * The whole header stays fixed above the grid: on a folder with a hundred tiles, "create a list"
 * must not be something the user has to scroll to find. Both actions share the width so they read
 * as one action bar instead of two loose buttons.
 */
@Composable
private fun HubHeader(
    path: List<ListsHubNode>,
    listsInLevel: Int,
    foldersInLevel: Int,
    onNavigate: (Long?) -> Unit,
    onCreateFolder: () -> Unit,
    onCreateList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = LibrarySpacing.Tight, bottom = LibrarySpacing.Item),
    ) {
        // At the root the section bar above already says "قوائمي": repeating it here cost a
        // heading, a redundant count and 60dp of the first screenful.
        if (path.size > 1) {
            HubBreadcrumb(
                path = path,
                listsInLevel = listsInLevel,
                foldersInLevel = foldersInLevel,
                onNavigate = onNavigate,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = LibrarySpacing.Tight),
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            Button(
                onClick = onCreateList,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(LibrarySpacing.Item))
                Text(
                    text = stringResource(R.string.library_new_list),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onCreateFolder,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Filled.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(LibrarySpacing.Item))
                Text(
                    text = stringResource(R.string.library_folder_new),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The way back and the trail of folders the user walked through to reach this level. */
@Composable
private fun HubBreadcrumb(
    path: List<ListsHubNode>,
    listsInLevel: Int,
    foldersInLevel: Int,
    onNavigate: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onNavigate(path[path.size - 2].folder?.id) }) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.library_hub_back),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                path.forEachIndexed { index, node ->
                    if (index > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    val label = node.folder?.name
                        ?: stringResource(R.string.library_hub_breadcrumb_root)
                    HubCrumb(
                        label = label,
                        isCurrent = index == path.lastIndex,
                        description = stringResource(R.string.library_hub_breadcrumb_desc, label),
                        onClick = { onNavigate(node.folder?.id) },
                    )
                }
            }
            if (listsInLevel > 0 || foldersInLevel > 0) {
                Text(
                    text = stringResource(
                        R.string.library_folder_summary,
                        listsCount(listsInLevel),
                        foldersCount(foldersInLevel),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = LibrarySpacing.Item),
                )
            }
        }
    }
}

/**
 * One step of the trail.
 *
 * The current level is a label, not a disabled button: a greyed-out button reads as
 * "unavailable" when it means "you are here".
 */
@Composable
private fun HubCrumb(
    label: String,
    isCurrent: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isCurrent) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.padding(horizontal = LibrarySpacing.Item),
        )
    } else {
        TextButton(
            onClick = onClick,
            modifier = modifier.semantics { contentDescription = description },
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The folder a new folder will be created in (null = the top level). */
private data class FolderTarget(
    val parentId: Long?,
    val initialName: String = "",
    val id: Long? = null,
)

/** The chain of nodes from the root down to [folderId]; empty when the folder is gone. */
private fun pathTo(hub: ListsHubNode, folderId: Long?): List<ListsHubNode> =
    if (folderId == null) {
        listOf(hub)
    } else {
        hub.childFolders.firstOrNull { it.folder?.id == folderId }?.let { listOf(hub, it) }
            ?: hub.childFolders.firstNotNullOfOrNull { child ->
                pathTo(child, folderId).takeIf { it.isNotEmpty() }?.let { listOf(hub) + it }
            }.orEmpty()
    }

/** The node of one folder, or the root for null. */
private fun nodeAt(hub: ListsHubNode, folderId: Long?): ListsHubNode? =
    if (folderId == null) {
        hub
    } else {
        hub.childFolders.firstOrNull { it.folder?.id == folderId }
            ?: hub.childFolders.firstNotNullOfOrNull { child -> nodeAt(child, folderId) }
    }

/** Every folder with its depth, for the "move to folder" picker. */
private fun flattenFolders(hub: ListsHubNode): List<Pair<ListFolder, Int>> {
    val result = mutableListOf<Pair<ListFolder, Int>>()

    fun visit(node: ListsHubNode, depth: Int) {
        node.childFolders.forEach { child ->
            val folder = child.folder ?: return@forEach
            result += folder to depth
            visit(child, depth + 1)
        }
    }

    visit(hub, 0)
    return result
}

/** A folder tile: four covers in a 2×2 preview above the same footer a list tile uses. */
@Composable
private fun FolderTile(
    folder: ListFolder,
    childFolders: Int,
    lists: Int,
    previews: List<String>,
    onClick: () -> Unit,
    onCreateChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HubTile(
        name = folder.name,
        onClick = onClick,
        modifier = modifier,
        menuLabel = stringResource(R.string.library_folder_actions, folder.name),
        menu = { open ->
            FolderMenu(
                onDismiss = open,
                onCreateChild = onCreateChild,
                onRename = onRename,
                onDelete = onDelete,
            )
        },
        subtitle = stringResource(
            R.string.library_folder_summary,
            listsCount(lists),
            foldersCount(childFolders),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (previews.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                }
            } else {
                FolderPreviewGrid(previews = previews)
            }
            // A folder may preview a single cover, which otherwise looks exactly like a list tile.
            FolderBadge(modifier = Modifier.align(Alignment.TopStart).padding(LibrarySpacing.Item))
        }
    }
}

/**
 * The two kinds of list a user can create.
 *
 * A plain list is filled by hand; a smart list is a saved rule set and fills itself. The choice is
 * asked once, at creation, because it decides how the list is edited for the rest of its life.
 */
@Composable
private fun NewListChoiceDialog(
    onDismiss: () -> Unit,
    onPickPlain: () -> Unit,
    onPickSmart: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_smart_choice_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item)) {
                Text(
                    text = stringResource(R.string.library_smart_choice_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                ListKindOption(
                    title = stringResource(R.string.library_smart_choice_plain),
                    description = stringResource(R.string.library_smart_choice_plain_desc),
                    onClick = onPickPlain,
                )
                ListKindOption(
                    title = stringResource(R.string.library_smart_choice_smart),
                    description = stringResource(R.string.library_smart_choice_smart_desc),
                    onClick = onPickSmart,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

/** One choice of the creation dialog: its name on top, what it means underneath. */
@Composable
private fun ListKindOption(title: String, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget),
    ) {
        Column(modifier = Modifier.padding(LibrarySpacing.Section)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The badge that tells a folder tile apart from a list tile. */
@Composable
private fun FolderBadge(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = FOLDER_BADGE_ALPHA),
        contentColor = MaterialTheme.colorScheme.primary,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
            modifier = Modifier.padding(horizontal = LibrarySpacing.Item, vertical = 3.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = stringResource(R.string.library_folder_badge),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private const val FOLDER_BADGE_ALPHA = 0.9f

/**
 * The preview mosaic: one cover fills the tile, two split it into tall columns, three add a wide
 * cover underneath, four make a 2×2.
 *
 * Grouping the covers this way means the artwork always fills the tile — two small posters floating
 * above an empty grey block read as a broken image, not as a preview. Folders and lists share it,
 * because a board of covers is what makes a level look like a board (docs/LISTS_REFERENCE_PROJECTS.md
 * §3.2).
 */
@Composable
internal fun FolderPreviewGrid(previews: List<String>, modifier: Modifier = Modifier) {
    when (previews.size) {
        // One cover reads as the tile's own art; a 2×2 grid with three empty cells looked like a
        // broken image instead of a preview.
        1 -> ListItemImage(
            path = previews.single(),
            contentDescription = null,
            modifier = modifier.fillMaxSize(),
        )

        2 -> Row(
            modifier = modifier
                .fillMaxSize()
                .padding(LibrarySpacing.Tight),
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
        ) {
            previews.forEach { preview ->
                PreviewCell(path = preview, modifier = Modifier.weight(1f).fillMaxSize())
            }
        }

        3 -> Column(
            modifier = modifier
                .fillMaxSize()
                .padding(LibrarySpacing.Tight),
            verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
            ) {
                previews.take(2).forEach { preview ->
                    PreviewCell(path = preview, modifier = Modifier.weight(1f).fillMaxSize())
                }
            }
            PreviewCell(
                path = previews[2],
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }

        else -> Column(
            modifier = modifier
                .fillMaxSize()
                .padding(LibrarySpacing.Tight),
            verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
        ) {
            previews.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
                ) {
                    row.forEach { preview ->
                        PreviewCell(path = preview, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                    if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PreviewCell(path: String, modifier: Modifier = Modifier) {
    // A TMDB poster is a bare `poster_path`, not a URL: ListItemImage resolves it, which is exactly
    // why the folder preview used to stay an empty shimmer.
    ListItemImage(
        path = path,
        contentDescription = null,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

/** The folder actions, opened from the tile's own menu button. */
@Suppress("MultipleEmitters")
@Composable
private fun FolderMenu(
    onDismiss: () -> Unit,
    onCreateChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = stringResource(R.string.library_folder_child)) },
        leadingIcon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
        onClick = {
            onDismiss()
            onCreateChild()
        },
    )
    DropdownMenuItem(
        text = { Text(text = stringResource(R.string.library_folder_rename)) },
        onClick = {
            onDismiss()
            onRename()
        },
    )
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(R.string.library_folder_delete),
                color = MaterialTheme.colorScheme.error,
            )
        },
        onClick = {
            onDismiss()
            onDelete()
        },
    )
}

@Composable
private fun FolderNameDialog(
    target: FolderTarget?,
    existingNames: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String, Long?) -> Unit,
) {
    if (target == null) return
    var name by remember(target) { mutableStateOf(target.initialName) }
    val trimmed = name.trim()
    val duplicate = existingNames.any { it.equals(trimmed, ignoreCase = true) }
    val canConfirm = trimmed.isNotEmpty() && !duplicate
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (target.id == null) R.string.library_folder_new else R.string.library_folder_rename,
                ),
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(text = stringResource(R.string.library_folder_name_hint)) },
                isError = duplicate,
                supportingText = if (duplicate) {
                    { Text(text = stringResource(R.string.library_folder_name_duplicate)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { if (canConfirm) onConfirm(trimmed, target.parentId) },
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed, target.parentId) },
                enabled = canConfirm,
            ) { Text(text = stringResource(R.string.library_editor_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.library_cancel)) }
        },
    )
}

@Composable
private fun MoveToListDialog(
    list: CustomList,
    folders: List<Pair<ListFolder, Int>>,
    onDismiss: () -> Unit,
    onConfirm: (Long?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_move_to_folder)) },
        text = {
            MoveFolderList(
                folders = folders,
                list = list,
                onSelect = onConfirm,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.library_cancel)) }
        },
    )
}

/** The destination picker: the root plus every folder, filtered by what the user types. */
@Composable
private fun MoveFolderList(
    folders: List<Pair<ListFolder, Int>>,
    list: CustomList,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(folders, query) {
        if (query.isBlank()) {
            folders
        } else {
            folders.filter { (folder, _) -> folder.name.contains(query.trim(), ignoreCase = true) }
        }
    }
    Column(modifier = modifier) {
        if (folders.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text(text = stringResource(R.string.library_move_search_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = MOVE_LIST_MAX_HEIGHT),
            verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
        ) {
            item(key = "root") {
                MoveTarget(
                    label = stringResource(R.string.library_move_to_root),
                    depth = 0,
                    selected = list.folderId == null,
                    onClick = { onSelect(null) },
                )
            }
            items(filtered.size, key = { filtered[it].first.id }) { index ->
                val (folder, depth) = filtered[index]
                MoveTarget(
                    label = folder.name,
                    depth = depth,
                    selected = list.folderId == folder.id,
                    onClick = { onSelect(folder.id) },
                )
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.library_move_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(LibrarySpacing.Section),
                    )
                }
            }
        }
    }
}

/** One destination row: a real 48dp target that reports its selected state to accessibility. */
@Composable
private fun MoveTarget(label: String, depth: Int, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .semantics {
                role = Role.Button
                this.selected = selected
            },
    ) {
        Row(
            modifier = Modifier.padding(
                start = LibrarySpacing.Item + INDENT * depth,
                end = LibrarySpacing.Item,
                top = LibrarySpacing.Section,
                bottom = LibrarySpacing.Section,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            Icon(
                imageVector = if (label == stringResource(R.string.library_move_to_root)) {
                    Icons.Filled.PlaylistAdd
                } else {
                    Icons.Filled.Folder
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.library_move_current),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * The shared tile frame both a folder and a list use: a cover above a solid footer with the name,
 * the subtitle and the menu. Nothing is painted over the artwork, so contrast never depends on the
 * poster and the menu target is a full 48dp.
 */
@Composable
internal fun HubTile(
    name: String,
    onClick: () -> Unit,
    subtitle: String?,
    menuLabel: String,
    menu: @Composable (onDismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .height(TILE_HEIGHT),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                cover()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = LibrarySpacing.Section, end = LibrarySpacing.Tight)
                    .padding(vertical = LibrarySpacing.Tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HubTileCaption(name = name, subtitle = subtitle, modifier = Modifier.weight(1f))
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(MinTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = menuLabel,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        menu { menuOpen = false }
                    }
                }
            }
        }
    }
}

/** The tile's caption: the name and the count under it. */
@Composable
private fun HubTileCaption(name: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The order of the lists of a level; [HubSort.MANUAL] is the arrangement the user built. */
private fun listComparator(sort: HubSort): Comparator<CustomList> = when (sort) {
    HubSort.MANUAL -> compareBy { it.sortOrder }
    HubSort.NEWEST -> compareByDescending { it.createdAt }
    HubSort.NAME -> Comparator { left, right -> arabicCollator.compare(left.name, right.name) }
}

/** The order of the folders of a level; the same rules the lists follow. */
private fun folderComparator(sort: HubSort): Comparator<ListsHubNode> = when (sort) {
    HubSort.MANUAL -> compareBy { it.folder?.sortOrder ?: 0 }
    HubSort.NEWEST -> compareByDescending { it.folder?.createdAt ?: 0L }
    HubSort.NAME -> Comparator { left, right ->
        arabicCollator.compare(left.folder?.name.orEmpty(), right.folder?.name.orEmpty())
    }
}

private val TILE_MIN_WIDTH = 152.dp
private val TILE_HEIGHT = 214.dp
private val INDENT = 16.dp
private val MOVE_LIST_MAX_HEIGHT = 320.dp

/** How many covers a tile mosaic shows: two columns by two rows. */
internal const val PREVIEW_COUNT = 4
