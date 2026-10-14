package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.profile.SharedProfileViewModel

/** Public entry point of the read-only shared profile, opened from a `tvt://profile?data=` link. */
@Composable
fun SharedProfileRoute(
    payload: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SharedProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(payload) { viewModel.load(payload) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SharedProfileContent(state = state, onBack = onBack, modifier = modifier)
}
