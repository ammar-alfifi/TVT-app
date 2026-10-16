package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.library.ListEditorViewModel

/** Public entry point of the create/rename-list form. */
@Composable
fun ListEditorRoute(
    listId: Long?,
    onBack: () -> Unit,
    onSaveSuccess: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ListEditorViewModel = hiltViewModel(),
) {
    LaunchedEffect(listId) { viewModel.load(listId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSaved by rememberUpdatedState(onSaveSuccess)
    LaunchedEffect(state.saved) { if (state.saved) currentOnSaved() }

    ListEditorContent(
        state = state,
        onBack = onBack,
        onNameChange = viewModel::onNameChange,
        onDescriptionChange = viewModel::onDescriptionChange,
        onCoverChange = viewModel::onCoverChange,
        onToggleField = viewModel::onToggleField,
        onSave = viewModel::onSave,
        modifier = modifier,
    )
}
