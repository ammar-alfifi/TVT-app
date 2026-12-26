package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.library.SmartListEditorViewModel

/** Public entry point of the smart-list rule editor; [listId] null means "create". */
@Composable
fun SmartListEditorRoute(
    listId: Long?,
    onBack: () -> Unit,
    onSaveSuccess: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SmartListEditorViewModel = hiltViewModel(),
) {
    LaunchedEffect(listId) { viewModel.load(listId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSaved by rememberUpdatedState(onSaveSuccess)
    LaunchedEffect(state.saved) { if (state.saved) currentOnSaved() }

    SmartListEditorContent(
        state = state,
        onBack = onBack,
        onNameChange = viewModel::onNameChange,
        onDescriptionChange = viewModel::onDescriptionChange,
        onScopeSelect = viewModel::onScopeSelect,
        onTemplateSelect = viewModel::onTemplateSelect,
        onNumberChange = viewModel::onNumberChange,
        onWatchStateSelect = viewModel::onWatchStateSelect,
        onWatchlistSelect = viewModel::onWatchlistSelect,
        onLikedSelect = viewModel::onLikedSelect,
        onReviewSelect = viewModel::onReviewSelect,
        onSortSelect = viewModel::onSortSelect,
        onGenreSelect = viewModel::onGenreSelect,
        onLibraryMembershipSelect = viewModel::onLibraryMembershipSelect,
        onMemberListSelect = viewModel::onMemberListSelect,
        onShowSelect = viewModel::onShowSelect,
        onUnratedOnlyChange = viewModel::onUnratedOnlyChange,
        onAnimeOnlyChange = viewModel::onAnimeOnlyChange,
        onSave = viewModel::onSave,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}
