package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.PublicProfileViewModel

/** One shelf of a live public profile on its own screen, under the owner's header. */
@Composable
fun PublicCloudProfileSectionRoute(
    username: String,
    token: String,
    sectionKey: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    viewModel: PublicProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(username, token) { viewModel.loadLive(username, token) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PublicProfileSectionScreen(
        state = state,
        sectionKey = sectionKey,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refreshLive,
        modifier = modifier,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
        onImportList = viewModel::importSharedList,
        onConsumeImportNotice = viewModel::consumeImportNotice,
    )
}
