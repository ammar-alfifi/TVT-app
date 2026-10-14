package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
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
    onEditList: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var listToDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    val deletedMessage = stringResource(R.string.library_list_deleted)
    val duplicatedMessage = stringResource(R.string.library_list_duplicated)

    LibraryContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onTabSelect = viewModel::onTabSelect,
        onKindSelect = viewModel::onKindSelect,
        onFilterSelect = viewModel::onRatingFilterSelect,
        onSortSelect = viewModel::onRatingSortSelect,
        onMediaClick = onMediaClick,
        onListClick = onListClick,
        onCreateList = onCreateList,
        onEditList = onEditList,
        onDeleteList = { listId -> listToDelete = listId },
        onDuplicateList = { listId ->
            viewModel.onDuplicateList(listId)
            scope.launch { snackbarHostState.showSnackbar(duplicatedMessage) }
        },
        modifier = modifier,
    )

    val pendingDelete = listToDelete
    if (pendingDelete != null) {
        DeleteListDialog(
            onDismiss = { listToDelete = null },
            onConfirm = {
                listToDelete = null
                viewModel.onDeleteList(pendingDelete)
                scope.launch { snackbarHostState.showSnackbar(deletedMessage) }
            },
        )
    }
}
