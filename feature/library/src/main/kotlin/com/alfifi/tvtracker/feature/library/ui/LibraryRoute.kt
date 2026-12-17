package com.alfifi.tvtracker.feature.library.ui
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.LibraryViewModel
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.R

/**
 * Public entry point of the library feature: the continue-watching rail, the three pinned lists and
 * the custom-lists manager, as one surface. Media taps navigate to the details screen, pinned-list
 * taps to the pinned list screen, and list taps to the list screen.
 */
@Suppress("LongMethod") // one screen's wiring: snackbars, dialogs and the surface call.
@Composable
fun LibraryRoute(
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditList: (Long) -> Unit,
    onEditSmartList: (Long) -> Unit,
    onPinnedListClick: (PinnedListKind) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var listToDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    val deletedMessage = stringResource(R.string.library_list_deleted)
    val folderDeletedMessage = stringResource(R.string.library_folder_deleted)
    val folderCreatedMessage = stringResource(R.string.library_folder_created)
    val writeFailedMessage = stringResource(R.string.library_write_failed)

    LibraryContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onContinueWatchingToggle = viewModel::onContinueWatchingToggle,
        onContinueWatchingDismiss = viewModel::onContinueWatchingDismiss,
        onContinueWatchingUndo = viewModel::onContinueWatchingUndo,
        onPinnedListClick = onPinnedListClick,
        onMediaClick = onMediaClick,
        onListClick = onListClick,
        onCreateList = onCreateList,
        onCreateSmartList = onCreateSmartList,
        onEditList = onEditList,
        onEditSmartList = onEditSmartList,
        onDeleteList = { listId -> listToDelete = listId },
        onShareList = viewModel::onShareList,
        onCreateFolder = viewModel::onCreateFolder,
        onRenameFolder = viewModel::onRenameFolder,
        onDeleteFolder = viewModel::onDeleteFolder,
        onMoveList = viewModel::onMoveListToFolder,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )

    val context = LocalContext.current
    LaunchedEffect(state.announcement) {
        val announcement = state.announcement ?: return@LaunchedEffect
        val text = when (announcement) {
            com.alfifi.tvtracker.feature.library.LibraryAnnouncement.FolderCreated -> folderCreatedMessage
            com.alfifi.tvtracker.feature.library.LibraryAnnouncement.FolderDeleted -> folderDeletedMessage
            com.alfifi.tvtracker.feature.library.LibraryAnnouncement.ListDeleted -> deletedMessage
            com.alfifi.tvtracker.feature.library.LibraryAnnouncement.WriteFailed -> writeFailedMessage
        }
        snackbarHostState.showSnackbar(text)
        viewModel.onAnnouncementShown()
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
            onDismiss = viewModel::onShareDismiss,
            onRevokeLiveLink = viewModel::onRevokeShareLink,
        )
    }

    val pendingDelete = listToDelete
    if (pendingDelete != null) {
        val list = state.lists.firstOrNull { it.id == pendingDelete }
        DeleteListDialog(
            listName = list?.name.orEmpty(),
            smartList = list?.kind is CustomListKind.Smart,
            onDismiss = { listToDelete = null },
            onConfirm = {
                listToDelete = null
                viewModel.onDeleteList(pendingDelete)
            },
        )
    }
}
