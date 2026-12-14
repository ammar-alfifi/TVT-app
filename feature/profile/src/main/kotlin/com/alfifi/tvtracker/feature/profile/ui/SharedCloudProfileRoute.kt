package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.SharedCloudProfileViewModel

/** Public entry point of the read-only shared cloud profile, opened from a `?cloudProfile=…` link. */
@Composable
fun SharedCloudProfileRoute(
    username: String,
    token: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    viewModel: SharedCloudProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(username, token) { viewModel.load(username, token) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SharedCloudProfileContent(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        modifier = modifier,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
    )
}
