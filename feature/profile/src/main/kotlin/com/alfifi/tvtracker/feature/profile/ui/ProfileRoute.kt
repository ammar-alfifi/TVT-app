package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.ProfileViewModel
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.launch

/**
 * Public entry point of the profile feature: the account header, its tab grids and the
 * edit/share dialogs. Media taps go to the details screen, list taps to the list screen.
 */
@Composable
fun ProfileRoute(
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onBadges: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var editOpen by rememberSaveable { mutableStateOf(false) }
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    var shareLink by remember { mutableStateOf<String?>(null) }

    val copiedMessage = stringResource(R.string.share_copied)
    val failedMessage = stringResource(R.string.share_failed)

    LaunchedEffect(shareOpen) {
        if (shareOpen) shareLink = viewModel.shareLink()
    }

    ProfileContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onTabSelect = viewModel::onTabSelect,
        onSortSelect = viewModel::onSortSelect,
        onMediaClick = onMediaClick,
        onListClick = onListClick,
        onEdit = { editOpen = true },
        onBadges = onBadges,
        onShare = { shareOpen = true },
        onOpenLibrary = onOpenLibrary,
        modifier = modifier,
    )

    if (editOpen) {
        ProfileEditDialog(
            profile = state.profile,
            onDismiss = { editOpen = false },
            onSave = { name, imageUrl, coverUrl ->
                editOpen = false
                viewModel.onSaveProfile(name, imageUrl, coverUrl)
            },
        )
    }

    if (shareOpen) {
        ShareProfileDialog(
            state = state,
            link = shareLink,
            onDismiss = { shareOpen = false },
            onCopySuccess = { scope.launch { snackbarHostState.showSnackbar(copiedMessage) } },
            onShareFailure = { scope.launch { snackbarHostState.showSnackbar(failedMessage) } },
        )
    }
}
