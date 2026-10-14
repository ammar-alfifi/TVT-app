package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.CustomListDetailViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.launch

/** Public entry point of the custom-list screen (drag reorder, remove, export, rename). */
@Composable
fun CustomListDetailRoute(
    listId: Long,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onEdit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CustomListDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(listId) { viewModel.load(listId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.library_export_copied)

    CustomListDetailContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onMove = viewModel::onMove,
        onRemove = viewModel::onRemove,
        onItemClick = { item -> onMediaClick(item.toSummary()) },
        onExport = viewModel::onExport,
        onEdit = { onEdit(listId) },
        onExportDismiss = viewModel::onExportDismiss,
        onCopySuccess = { scope.launch { snackbarHostState.showSnackbar(copiedMessage) } },
        modifier = modifier,
    )
}
