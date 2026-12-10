package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.profile.BadgesViewModel

/** Public entry point of the achievements screen. */
@Composable
fun BadgesRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BadgesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BadgesContent(
        state = state,
        onBack = onBack,
        onCategorySelect = viewModel::onCategorySelect,
        onRetry = viewModel::onRetry,
        modifier = modifier,
    )
}
