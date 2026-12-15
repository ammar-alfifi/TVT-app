package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.PublicProfileViewModel

/** One shelf of a snapshot public profile on its own screen, under the owner's header. */
@Composable
fun PublicProfileSectionRoute(
    payload: String,
    sectionKey: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    viewModel: PublicProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(payload) { viewModel.loadSnapshot(payload) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PublicProfileSectionScreen(
        state = state,
        sectionKey = sectionKey,
        onBack = onBack,
        onRetry = viewModel::retry,
        modifier = modifier,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
    )
}
