package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.PublicProfileViewModel

/** Public entry point of the public profile, opened from a `?cloudProfile=…` live link. */
@Composable
fun PublicCloudProfileRoute(
    username: String,
    token: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    onOpenSection: (String) -> Unit = {},
    viewModel: PublicProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(username, token) { viewModel.loadLive(username, token) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PublicProfileScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refreshLive,
        onOpenSection = onOpenSection,
        modifier = modifier,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
        onImportList = viewModel::importSharedList,
        onConsumeImportNotice = viewModel::consumeImportNotice,
    )
}
