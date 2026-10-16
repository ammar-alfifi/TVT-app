package com.alfifi.tvtracker.feature.notifications.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.notifications.NotificationPermissions
import com.alfifi.tvtracker.feature.notifications.NotificationsViewModel
import com.alfifi.tvtracker.feature.notifications.R

/**
 * Public entry point of the notification centre.
 *
 * Handles the contextual `POST_NOTIFICATIONS` request (never at startup), refreshes the permission
 * state on every resume (so returning from system settings is reflected) and reports the result of
 * a manual check in a Snackbar.
 */
@Composable
fun NotificationsRoute(
    onMediaClick: (String, Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var permissionRefreshKey by remember { mutableIntStateOf(0) }
    val permissionGranted = remember(permissionRefreshKey) {
        NotificationPermissions.isGranted(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { permissionRefreshKey++ }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRefreshKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val noneMessage = stringResource(R.string.notifications_checked_none)
    val failedMessage = stringResource(R.string.notifications_checked_failed)

    LaunchedEffect(viewModel) {
        viewModel.checkResults.collect { posted ->
            snackbarHostState.showSnackbar(
                checkResultMessage(posted, noneMessage, failedMessage) {
                    context.getString(R.string.notifications_checked_some, it)
                },
            )
        }
    }

    NotificationsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        permissionGranted = permissionGranted,
        onRequestPermission = {
            if (NotificationPermissions.requiresRequest()) {
                permissionLauncher.launch(NotificationPermissions.PERMISSION)
            } else {
                NotificationPermissions.openSystemSettings(context)
            }
        },
        onOpenSystemSettings = { NotificationPermissions.openSystemSettings(context) },
        onFilterSelect = viewModel::onFilterSelect,
        onCheckNow = viewModel::onCheckNow,
        onClearUnread = viewModel::onClearUnread,
        onClearHistory = viewModel::onClearHistory,
        onOpen = { notification ->
            viewModel.onOpen(notification)
            notification.mediaId?.let { mediaId ->
                onMediaClick(notification.mediaType ?: MOVIE, mediaId)
            }
        },
        onDelete = viewModel::onDelete,
        onAction = viewModel::onAction,
        onEnableChange = viewModel::onEnableChange,
        onToggleType = viewModel::onToggleType,
        onIntervalChange = viewModel::onIntervalChange,
        modifier = modifier,
    )
}

private const val MOVIE = "movie"

/** Snackbar text for a manual check: `posted < 0` means the check failed. */
private fun checkResultMessage(
    posted: Int,
    noneMessage: String,
    failedMessage: String,
    someMessage: (Int) -> String,
): String = when {
    posted < 0 -> failedMessage
    posted == 0 -> noneMessage
    else -> someMessage(posted)
}
