package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.PublicProfileViewModel

/** Public entry point of the public profile, opened from a `…/profile?data=` snapshot link. */
@Composable
fun PublicProfileRoute(
    payload: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    onOpenSection: (String) -> Unit = {},
    viewModel: PublicProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(payload) { viewModel.loadSnapshot(payload) }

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
    )
}
