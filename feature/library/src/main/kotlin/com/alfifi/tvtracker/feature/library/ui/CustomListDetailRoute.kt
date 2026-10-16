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
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.feature.library.AddItemsViewModel
import com.alfifi.tvtracker.feature.library.CustomListDetailViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/**
 * Public entry point of the custom-list screen (drag reorder, remove, export, rename).
 *
 * [addItemsViewModel] is acquired here as a composable default parameter (the rule-compliant way)
 * and forwarded to [AddItemsSheet] on purpose: the route must call `onExpand` on that same instance
 * before the sheet is composed, so both composables share the screen's ViewModel.
 */
@Suppress("ViewModelForwarding")
@Composable
fun CustomListDetailRoute(
    listId: Long,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CustomListDetailViewModel = hiltViewModel(),
    addItemsViewModel: AddItemsViewModel = hiltViewModel(),
) {
    LaunchedEffect(listId) { viewModel.load(listId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.library_export_copied)

    var addItemsOpen by rememberSaveable { mutableStateOf(false) }

    CustomListDetailContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onMove = viewModel::onMove,
        onRemove = viewModel::onRemove,
        onItemClick = { item ->
            val summary = item.toSummary()
            if (summary != null) {
                onMediaClick(summary)
            } else {
                val ref = parseListItemKey(item.itemKey)
                when (ref) {
                    is ListItemRef.Person -> onPersonClick(ref.personId)
                    is ListItemRef.Character -> onPersonClick(ref.personId)
                    else -> Unit
                }
            }
        },
        onSetItemRating = viewModel::onSetItemRating,
        onExpand = { item ->
            addItemsViewModel.onExpand(item)
            addItemsOpen = true
        },
        onAddItems = { addItemsOpen = true },
        onExport = viewModel::onExport,
        onEdit = { onEdit(listId) },
        onExportDismiss = viewModel::onExportDismiss,
        onCopySuccess = { scope.launch { snackbarHostState.showSnackbar(copiedMessage) } },
        modifier = modifier,
    )

    if (addItemsOpen) {
        AddItemsSheet(
            listId = listId,
            onDismiss = { addItemsOpen = false },
            viewModel = addItemsViewModel,
        )
    }
}
