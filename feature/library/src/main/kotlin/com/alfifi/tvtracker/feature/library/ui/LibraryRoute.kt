package com.alfifi.tvtracker.feature.library.ui

import android.content.Context
import android.content.Intent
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
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.LibraryTab
import com.alfifi.tvtracker.feature.library.LibraryViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * Public entry point of the library feature: the watchlist / watched / ratings tabs plus the
 * custom-lists manager. Media taps navigate to the details screen, list taps to the list screen.
 */
@Composable
fun LibraryRoute(
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onCreateList: () -> Unit,
    onCreateSmartList: () -> Unit,
    onEditList: (Long) -> Unit,
    onEditSmartList: (Long) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: LibraryTab? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var initialTabApplied by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(initialTab) {
        if (!initialTabApplied && initialTab != null) {
            viewModel.onTabSelect(initialTab)
            initialTabApplied = true
        }
    }

    // Paint the requested section on the first frame; the effect above syncs the ViewModel.
    val displayState = if (!initialTabApplied && initialTab != null) {
        state.copy(tab = initialTab)
    } else {
        state
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var listToDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var importOpen by rememberSaveable { mutableStateOf(false) }

    val deletedMessage = stringResource(R.string.library_list_deleted)
    val folderDeletedMessage = stringResource(R.string.library_folder_deleted)
    val folderCreatedMessage = stringResource(R.string.library_folder_created)
    val emptyExportMessage = stringResource(R.string.library_export_all_empty)
    val failedExportMessage = stringResource(R.string.library_export_all_failed)

    LibraryContent(
        state = displayState,
        snackbarHostState = snackbarHostState,
        onTabSelect = viewModel::onTabSelect,
        onKindSelect = viewModel::onKindSelect,
        onFilterSelect = viewModel::onRatingFilterSelect,
        onSortSelect = viewModel::onRatingSortSelect,
        onMediaSortSelect = viewModel::onMediaSortSelect,
        onLogFilterSelect = viewModel::onLogFilterSelect,
        onLogDateChange = viewModel::onLogDateChange,
        onLogRemove = viewModel::onLogRemove,
        onContinueWatchingToggle = viewModel::onContinueWatchingToggle,
        onContinueWatchingDismiss = viewModel::onContinueWatchingDismiss,
        onContinueWatchingUndo = viewModel::onContinueWatchingUndo,
        onMediaClick = onMediaClick,
        onListClick = onListClick,
        onCreateList = onCreateList,
        onCreateSmartList = onCreateSmartList,
        onEditList = onEditList,
        onEditSmartList = onEditSmartList,
        onDeleteList = { listId -> listToDelete = listId },
        onCreateFolder = { name, parentId ->
            viewModel.onCreateFolder(name, parentId)
            scope.launch { snackbarHostState.showSnackbar(folderCreatedMessage) }
        },
        onRenameFolder = viewModel::onRenameFolder,
        onDeleteFolder = { folderId ->
            viewModel.onDeleteFolder(folderId)
            scope.launch { snackbarHostState.showSnackbar(folderDeletedMessage) }
        },
        onMoveList = viewModel::onMoveListToFolder,
        onImportClick = { importOpen = true },
        onExportWebBackup = viewModel::onExportWebBackup,
        onClearFilters = viewModel::onClearFilters,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )

    val context = LocalContext.current
    LaunchedEffect(state.webBackup) {
        val payload = state.webBackup ?: return@LaunchedEffect
        shareBackup(context, payload)
        viewModel.onWebBackupHandled()
    }
    LaunchedEffect(state.webBackupEmpty, state.webBackupFailed) {
        when {
            state.webBackupEmpty -> {
                snackbarHostState.showSnackbar(emptyExportMessage)
                viewModel.onWebBackupHandled()
            }

            state.webBackupFailed -> {
                snackbarHostState.showSnackbar(failedExportMessage)
                viewModel.onWebBackupHandled()
            }
        }
    }

    if (importOpen) {
        ImportWebListDialog(onDismiss = { importOpen = false })
    }

    val pendingDelete = listToDelete
    if (pendingDelete != null) {
        val list = state.lists.firstOrNull { it.id == pendingDelete }
        DeleteListDialog(
            listName = list?.name.orEmpty(),
            isSmart = list?.isSmart == true,
            onDismiss = { listToDelete = null },
            onConfirm = {
                listToDelete = null
                viewModel.onDeleteList(pendingDelete)
                scope.launch { snackbarHostState.showSnackbar(deletedMessage) }
            },
        )
    }
}

/** Shares the web-shaped backup as text: the web's restore field accepts it as-is. */
private fun shareBackup(context: Context, payload: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_TEXT, payload)
    }
    context.startActivity(Intent.createChooser(intent, null))
}
