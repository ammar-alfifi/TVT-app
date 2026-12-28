@file:Suppress("TooManyFunctions") // one board: its header, its toolbar, its tiles and their dialogs.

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.alfifi.tvtracker.core.domain.format.arabicCollator
import com.alfifi.tvtracker.core.domain.format.matchesSearch
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListsHubNode
import com.alfifi.tvtracker.core.ui.component.ListItemImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * The library board: the user's shelves and lists as one board of cover tiles you walk *into*.
 *
 * Everything above the grid (the hero, the continue-watching rail, the pinned shelves) is a slot
 * the screen passes in, so the board owns one scroll and one mental model: the page above the
 * tiles scrolls away with them, and the tiles get the whole viewport.
 *
 * Navigation is explicit — a breadcrumb trail plus a back button in the section header — because
 * folders nest arbitrarily deep. Creating a list or a folder never requires scrolling to the end
 * of a hundred-tile grid: both live in the section header's own add button. The parameters are
 * one board's whole wiring: the state, the dialogs and the grid.
 */
@Suppress("LongMethod")
@Composable
internal fun LibraryBoard(
    hub: ListsHubNode,
    rootHeader: @Composable () -> Unit,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onShareList: (CustomList) -> Unit,
    onCreateFolder: (String, Long?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onMoveList: (Long, Long?) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditSmartList: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** False until the first read of the user's lists arrives: no «لا قوائم» before then (F7). */
    listsLoaded: Boolean = true,
) {
    // Survives rotation and process death: walking back to the root after a rotation was a bug.
    var currentFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    // The query filters while the user types: there is no submit button and nothing is stored.
    var query by rememberSaveable { mutableStateOf("") }
    // A temporary order over the user's own arrangement — it is never written back, so the board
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
        listsLoaded = listsLoaded,
        gridState = gridState,
        onOpenFolder = { navigateTo(it) },
        onCreateChildFolder = { newFolderParent = FolderTarget(it) },
        onRenameFolder = { renamingFolder = it },
        onDeleteFolder = { deletingFolder = it },
        onListClick = onListClick,
        // A smart list is edited through its rules, a plain one through its name and cover. A list
        // whose definition could not be read is repaired in the rule editor too: the manual editor
        // would open it as an ordinary empty list and quietly drop the rules on save.
        onEditList = { listId ->
            val kind = node.lists.firstOrNull { it.id == listId }?.kind
            if (kind is CustomListKind.Smart || kind is CustomListKind.NeedsRepair) {
                onEditSmartList(listId)
            } else {
                onEditList(listId)
            }
        },
        onDeleteList = onDeleteList,
        onShareList = onShareList,
        onMoveList = { movingList = it },
        onCreateList = onCreateList,
        modifier = modifier,
        // At the root the screen's own hero sits above the section header; inside a folder the
        // board opens straight on its trail, so a deep level is not pushed down by the root's
        // counters and rail.
        header = {
            if (path.size == 1) rootHeader()
            HubSectionHeader(
                path = path,
                listsInLevel = node.lists.size,
                foldersInLevel = folders.size,
                onNavigate = { navigateTo(it) },
                onCreateFolder = { newFolderParent = FolderTarget(openFolderId) },
                onCreateList = { choosingListKind = true },
                modifier = Modifier.padding(top = TvSpacing.sm),
            )
            HubToolbar(
                query = query,
                onQueryChange = { query = it },
                sort = sort,
                onSortSelect = { sort = it },
                // Nothing to reorder yet: the order menu only appears once the level holds
                // something. The field stays — typing straight away is why it is always on screen.
                showSort = node.lists.isNotEmpty() || folders.isNotEmpty(),
                modifier = Modifier.padding(top = TvSpacing.xs),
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

/** The orders the board offers on top of the arrangement the user built. */
private enum class HubSort { MANUAL, NEWEST, NAME }

/**
 * One board for the level: its folders, then its lists.
 *
 * Folders come first because they are the doors of the level — a level with thirty folders would
 * otherwise bury the lists the user came for — and both halves follow the order picked in the
 * toolbar. A folder carries four covers and a badge, a list carries the single poster it owns.
 */
@Composable
private fun HubGrid(
    folders: List<ListsHubNode>,
    lists: List<CustomList>,
    searching: Boolean,
    listsLoaded: Boolean,
    gridState: LazyGridState,
    onOpenFolder: (Long) -> Unit,
    onCreateChildFolder: (Long) -> Unit,
    onRenameFolder: (ListFolder) -> Unit,
    onDeleteFolder: (ListFolder) -> Unit,
    onListClick: (Long) -> Unit,
    onEditList: (Long) -> Unit,
    onDeleteList: (Long) -> Unit,
    onShareList: (CustomList) -> Unit,
    onMoveList: (CustomList) -> Unit,
    onCreateList: () -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = TILE_MIN_WIDTH),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvSpacing.md,
            end = TvSpacing.md,
            top = TvSpacing.xs,
            bottom = TvSpacing.lg,
        ),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item(key = "board-header", span = { GridItemSpan(maxLineSpan) }) {
            Column(modifier = Modifier.padding(bottom = TvSpacing.xxs)) { header() }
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
                onShare = { onShareList(list) },
            )
        }
        if (folders.isEmpty() && lists.isEmpty() && listsLoaded) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                // A search that matches nothing must not look like an empty library: the two
                // states carry different words, and only the empty one offers the first list.
                OwnerEmptyState(
                    searching = searching,
                    onCreateList = onCreateList,
                )
            }
        }
    }
}

@Composable
private fun OwnerEmptyState(
    searching: Boolean,
    onCreateList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LibraryEmptyState(
        title = stringResource(
            if (searching) R.string.library_hub_search_empty_title else R.string.library_hub_empty_title,
        ),
        description = stringResource(
            if (searching) R.string.library_hub_search_empty_desc else R.string.library_hub_empty_desc,
        ),
        icon = if (searching) Icons.Filled.Search else Icons.AutoMirrored.Filled.PlaylistAdd,
        actionLabel = if (searching) null else stringResource(R.string.library_new_list),
        onAction = if (searching) null else onCreateList,
        modifier = modifier,
    )
}

/**
 * The section header: the level's name (or its breadcrumb), its counts and one add button.
 *
 * The add button opens the two things a user can create here, named in the menu. A bare pair of
 * buttons used to take a whole row above the search field; one «+» with its menu keeps the same
 * two actions on one 48dp target without pushing the tiles down.
 */
@Composable
private fun HubSectionHeader(
    path: List<ListsHubNode>,
    listsInLevel: Int,
    foldersInLevel: Int,
    onNavigate: (Long?) -> Unit,
    onCreateFolder: () -> Unit,
    onCreateList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inFolder = path.size > 1
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        if (inFolder) {
            IconButton(onClick = { onNavigate(path[path.size - 2].folder?.id) }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.library_hub_back),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            if (inFolder) {
                HubBreadcrumb(path = path, onNavigate = onNavigate)
            } else {
                Text(
                    text = stringResource(R.string.library_section_lists),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // An empty level says it once, in its empty state («لا قوائم ولا مجلدات بعد»). A second
            // «لا قوائم · لا مجلدات» under the title is the same sentence twice on one screen.
            if (listsInLevel + foldersInLevel > 0) {
                Text(
                    text = stringResource(
                        R.string.library_folder_summary,
                        listsCount(listsInLevel),
                        foldersCount(foldersInLevel),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LibraryAddButton(
            onCreateList = onCreateList,
            onCreateFolder = onCreateFolder,
        )
    }
}

/**
 * The level's one creation control: a «+» that names its two actions in a menu.
 *
 * Both actions need a name, and both chips side by side took a row that pushed the tiles down; the
 * button keeps the two actions on one 48dp target and the menu still says what each one makes.
 */
@Composable
private fun LibraryAddButton(
    onCreateList: () -> Unit,
    onCreateFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { addOpen = true },
            modifier = Modifier.size(MinTouchTarget),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.library_create_actions),
            )
        }
        DropdownMenu(expanded = addOpen, onDismissRequest = { addOpen = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_new_list)) },
                leadingIcon = {
                    Icon(imageVector = Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                },
                onClick = {
                    addOpen = false
                    onCreateList()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_folder_new)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.CreateNewFolder, contentDescription = null)
                },
                onClick = {
                    addOpen = false
                    onCreateFolder()
                },
            )
        }
    }
}

/** The trail of folders the user walked through to reach this level; the last step is a label. */
@Composable
private fun HubBreadcrumb(
    path: List<ListsHubNode>,
    onNavigate: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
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
            val label = node.folder?.name ?: stringResource(R.string.library_hub_breadcrumb_root)
            HubCrumb(
                label = label,
                isCurrent = index == path.lastIndex,
                description = stringResource(R.string.library_hub_breadcrumb_desc, label),
                onClick = { onNavigate(node.folder?.id) },
            )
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
            modifier = modifier.padding(horizontal = TvSpacing.xs),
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

/**
 * The board's toolbar: one pill that filters the level while the user types, and one menu that
 * reorders it.
 *
 * The search field is always on screen — hiding it behind an icon costs a tap before the user can
 * even start typing — and the sort menu names the order it is currently in, so the grid is never
 * silently reordered.
 */
@Composable
private fun HubToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    sort: HubSort,
    onSortSelect: (HubSort) -> Unit,
    modifier: Modifier = Modifier,
    showSort: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        LibrarySearchField(
            query = query,
            onQueryChange = onQueryChange,
            modifier = Modifier.weight(1f),
        )
        if (showSort) {
            SortMenu(
                options = HubSort.entries.map { stringResource(it.labelRes()) },
                selectedIndex = HubSort.entries.indexOf(sort),
                onSelect = { onSortSelect(HubSort.entries[it]) },
                contentDescription = stringResource(R.string.library_hub_sort_menu),
            )
        }
    }
}

/**
 * The search field: the same `OutlinedTextField` the rest of the app filters with, so a field on
 * this screen is not a different control from a field anywhere else.
 */
@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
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
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
        modifier = modifier,
    )
}

@Composable
private fun HubSort.labelRes(): Int = when (this) {
    HubSort.MANUAL -> R.string.library_hub_sort_manual
    HubSort.NEWEST -> R.string.library_hub_sort_newest
    HubSort.NAME -> R.string.library_hub_sort_name
}

/** A folder tile: four covers in a 2×2 preview under the same caption a list tile uses. */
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
            FolderBadge(modifier = Modifier.align(Alignment.TopStart).padding(TvSpacing.xxs))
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
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
        Column(modifier = Modifier.padding(TvSpacing.sm)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The badge that tells a folder tile apart from a list tile: the app's themed overlay pill. */
@Composable
private fun FolderBadge(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = FOLDER_BADGE_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            modifier = Modifier.padding(horizontal = TvSpacing.xs, vertical = 3.dp),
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

private const val FOLDER_BADGE_ALPHA = 0.92f

/**
 * The preview mosaic: one cover fills the tile, two split it into tall columns, three add a wide
 * cover underneath, four make a 2×2.
 *
 * Grouping the covers this way means the artwork always fills the tile — two small posters floating
 * above an empty grey block read as a broken image, not as a preview.
 */
@Composable
internal fun FolderPreviewGrid(previews: List<String>, modifier: Modifier = Modifier) {
    when (previews.size) {
        1 -> ListItemImage(
            path = previews.single(),
            contentDescription = null,
            modifier = modifier.fillMaxSize(),
        )

        2 -> Row(
            modifier = modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
        ) {
            previews.forEach { preview ->
                PreviewCell(path = preview, modifier = Modifier.weight(1f).fillMaxSize())
            }
        }

        3 -> Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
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
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
        ) {
            previews.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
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
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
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
            androidx.compose.material3.OutlinedTextField(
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
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text(text = stringResource(R.string.library_move_search_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = TvSpacing.xs),
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = MOVE_LIST_MAX_HEIGHT),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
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
                        modifier = Modifier.padding(TvSpacing.sm),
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
                start = TvSpacing.xs + INDENT * depth,
                end = TvSpacing.xs,
                top = TvSpacing.sm,
                bottom = TvSpacing.sm,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Icon(
                imageVector = if (label == stringResource(R.string.library_move_to_root)) {
                    Icons.AutoMirrored.Filled.PlaylistAdd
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
 * The shared tile frame both a folder and a list use: the cover art on the app's card surface, a
 * footer that carries the name and the count, and the menu on the footer's own 48dp target.
 *
 * The caption sits *under* the artwork, exactly as the app draws every poster card: the theme's
 * `onSurface` colors stay readable in both themes, and no black scrim is needed over the art.
 */
@Composable
internal fun HubTile(
    name: String,
    subtitle: String?,
    menuLabel: String,
    onClick: () -> Unit,
    menu: @Composable (onDismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(TILE_ASPECT),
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
                    .padding(start = TvSpacing.sm, end = TvSpacing.xxs)
                    .padding(vertical = TvSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HubTileCaption(name = name, subtitle = subtitle, modifier = Modifier.weight(1f))
                TileMenu(menuLabel = menuLabel, menu = menu)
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

/** The tile's own menu button: a full 48dp target on the footer, sharing the card's own colors. */
@Composable
private fun TileMenu(
    menuLabel: String,
    menu: @Composable (onDismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { menuOpen = true },
            modifier = Modifier.size(MinTouchTarget),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = menuLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            menu { menuOpen = false }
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

/** Two tiles per 360dp phone; the adaptive grid grows to three or four on a tablet. */
internal val TILE_MIN_WIDTH = 156.dp

/** Cover art plus the footer caption, taller than wide — the shape of a poster, not of a card. */
private const val TILE_ASPECT = 0.72f
private val MOSAIC_GAP = 2.dp
private val INDENT = 16.dp
private val MOVE_LIST_MAX_HEIGHT = 320.dp

/** How many covers a tile mosaic shows: two columns by two rows. */
internal const val PREVIEW_COUNT = 4
