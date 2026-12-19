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
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.alfifi.tvtracker.core.ui.share.RatingShareDialog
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
    var shareScope by remember { mutableStateOf(ProfileShareScope.FULL) }
    var preparedShare by remember { mutableStateOf<PreparedProfileShare?>(null) }
    var shareLoading by remember { mutableStateOf(false) }
    var shareRevoked by remember { mutableStateOf(false) }
    var shareBusy by remember { mutableStateOf(false) }
    var ratingShare by remember { mutableStateOf<RatingShare?>(null) }
    var tokenStatus by remember { mutableStateOf<List<ProfileTokenInfo>>(emptyList()) }

    val copiedMessage = stringResource(R.string.share_copied)
    val failedMessage = stringResource(R.string.share_failed)
    val rotatedMessage = stringResource(R.string.share_rotated)
    val revokedMessage = stringResource(R.string.share_revoked)
    val manageFailedMessage = stringResource(R.string.share_manage_failed)
    val avatarSavedMessage = stringResource(R.string.profile_save_success)
    val avatarCloudFailedMessage = stringResource(R.string.profile_save_cloud_failed)

    LaunchedEffect(shareOpen, shareScope) {
        if (shareOpen) {
            shareLoading = true
            shareRevoked = false
            preparedShare = viewModel.prepareShare(shareScope)
            tokenStatus = (viewModel.profileShareStatus() as? CloudResult.Success)?.value ?: tokenStatus
            shareLoading = false
        }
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
        onShareRating = { ratingShare = it },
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
            share = preparedShare,
            shareLoading = shareLoading,
            shareRevoked = shareRevoked,
            shareBusy = shareBusy,
            scope = shareScope,
            cloudLinked = state.cloudUsername != null,
            tokenStatus = tokenStatus,
            onScopeChange = { shareScope = it },
            onRotate = {
                scope.launch {
                    shareBusy = true
                    val renewed = rotateShareLink(
                        viewModel = viewModel,
                        scope = shareScope,
                        currentStatus = tokenStatus,
                        onPrepared = { preparedShare = it },
                        onStatus = { tokenStatus = it },
                        onRevoked = { shareRevoked = it },
                    )
                    shareBusy = false
                    snackbarHostState.showSnackbar(if (renewed) rotatedMessage else manageFailedMessage)
                }
            },
            onRevoke = {
                scope.launch {
                    shareBusy = true
                    val revoked = revokeShareLink(
                        viewModel = viewModel,
                        scope = shareScope,
                        currentStatus = tokenStatus,
                        onPrepared = { preparedShare = it },
                        onStatus = { tokenStatus = it },
                        onRevoked = { shareRevoked = it },
                    )
                    shareBusy = false
                    snackbarHostState.showSnackbar(if (revoked) revokedMessage else manageFailedMessage)
                }
            },
            onDismiss = { shareOpen = false },
            onCopySuccess = { scope.launch { snackbarHostState.showSnackbar(copiedMessage) } },
            onShareFailure = { scope.launch { snackbarHostState.showSnackbar(failedMessage) } },
        )
    }
    RatingShareDialogHost(share = ratingShare, onDismiss = { ratingShare = null })
}

@Composable
private fun RatingShareDialogHost(share: RatingShare?, onDismiss: () -> Unit) {
    share?.let { RatingShareDialog(share = it, onDismiss = onDismiss) }
}

/** Renews the cloud token for [scope] and adopts the fresh link; false when the cloud refused. */
private suspend fun rotateShareLink(
    viewModel: ProfileViewModel,
    scope: ProfileShareScope,
    currentStatus: List<ProfileTokenInfo>,
    onPrepared: (PreparedProfileShare?) -> Unit,
    onStatus: (List<ProfileTokenInfo>) -> Unit,
    onRevoked: (Boolean) -> Unit,
): Boolean {
    val rotated = viewModel.rotateShare(scope)
    if (rotated !is CloudResult.Success) return false
    onPrepared(PreparedProfileShare(link = rotated.value, isCloud = true, scope = scope))
    onRevoked(false)
    onStatus((viewModel.profileShareStatus() as? CloudResult.Success)?.value ?: currentStatus)
    return true
}

/** Revokes the cloud token for [scope], leaving the sheet in its revoked state. */
private suspend fun revokeShareLink(
    viewModel: ProfileViewModel,
    scope: ProfileShareScope,
    currentStatus: List<ProfileTokenInfo>,
    onPrepared: (PreparedProfileShare?) -> Unit,
    onStatus: (List<ProfileTokenInfo>) -> Unit,
    onRevoked: (Boolean) -> Unit,
): Boolean {
    if (viewModel.revokeShare(scope) !is CloudResult.Success) return false
    onPrepared(null)
    onRevoked(true)
    onStatus((viewModel.profileShareStatus() as? CloudResult.Success)?.value ?: currentStatus)
    return true
}
