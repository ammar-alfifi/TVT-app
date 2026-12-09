package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ProfileSectionsViewModel
import com.alfifi.tvtracker.feature.profile.ProfileViewModel
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.launch

/**
 * Public entry point of the account tab: the identity screen plus the edit and share dialogs.
 * Media taps go to the details screen; library shortcuts switch to the library.
 */
@Composable
@Suppress("LongMethod") // the route owns lifecycle, one-shot save acknowledgement and both dialogs.
fun ProfileRoute(
    onMediaClick: (MediaSummary) -> Unit,
    onBadges: () -> Unit,
    onOpenLibrary: (ProfileLibrarySection) -> Unit,
    onOpenLibraryRoot: () -> Unit,
    onOpenWatchLog: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
    sectionsViewModel: ProfileSectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sections by sectionsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentState by androidx.compose.runtime.rememberUpdatedState(state)
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            // Only a failed load retries on resume: resubscribing every stream (and clearing
            // the failure flag) on every background/foreground cycle churned reads for nothing.
            if (event == Lifecycle.Event.ON_RESUME && currentState.failed) viewModel.onRetry()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var editOpen by rememberSaveable { mutableStateOf(false) }
    var editingAvatar by rememberSaveable { mutableStateOf<String?>(null) }
    var savePending by rememberSaveable { mutableStateOf(false) }
    var pendingAvatar by rememberSaveable { mutableStateOf<String?>(null) }
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    var shareLink by remember { mutableStateOf<String?>(null) }

    val copiedMessage = stringResource(R.string.share_copied)
    val failedMessage = stringResource(R.string.share_failed)
    val avatarSavedMessage = stringResource(R.string.profile_save_success)
    val avatarCloudFailedMessage = stringResource(R.string.profile_save_cloud_failed)

    LaunchedEffect(shareOpen) {
        if (shareOpen) shareLink = viewModel.shareLink()
    }

    LaunchedEffect(state.profileSaveCompleted) {
        if (state.profileSaveCompleted > 0 && savePending) {
            val previous = editingAvatar
            val current = pendingAvatar
            val cloudFailed = state.profileCloudSyncFailed
            editOpen = false
            editingAvatar = null
            savePending = false
            pendingAvatar = null
            viewModel.onProfileSaveHandled()
            if (previous != null && previous != current) deleteProfileImage(context.filesDir, previous)
            snackbarHostState.showSnackbar(
                if (cloudFailed) avatarCloudFailedMessage else avatarSavedMessage,
            )
        }
    }

    ProfileScreen(
        state = state,
        sections = sections,
        snackbarHostState = snackbarHostState,
        onMediaClick = onMediaClick,
        onEdit = {
            editingAvatar = state.profile.imageUrl
            savePending = false
            pendingAvatar = null
            editOpen = true
        },
        onBadges = onBadges,
        onShare = { shareOpen = true },
        onOpenLibrary = onOpenLibrary,
        onOpenLibraryRoot = onOpenLibraryRoot,
        onOpenWatchLog = onOpenWatchLog,
        onOpenCloud = onOpenCloud,
        onOpenSettings = onOpenSettings,
        onRetry = viewModel::onRetry,
        modifier = modifier,
    )

    if (editOpen) {
        ProfileEditDialog(
            profile = state.profile,
            displayName = state.displayName,
            initialCloudImage = state.cloudProfileImage,
            cloudLinked = state.cloudUsername != null,
            saving = state.profileSaving,
            saveFailed = state.profileSaveFailed,
            onDismiss = { editOpen = false },
            onSave = { localImage, cloudImage ->
                savePending = true
                pendingAvatar = localImage
                viewModel.onSaveProfile(localImage, cloudImage)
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
