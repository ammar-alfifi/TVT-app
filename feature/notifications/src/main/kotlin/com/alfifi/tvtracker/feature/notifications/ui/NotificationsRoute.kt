package com.alfifi.tvtracker.feature.notifications.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.notifications.NotificationPermissions
import com.alfifi.tvtracker.feature.notifications.NotificationsEvent
import com.alfifi.tvtracker.feature.notifications.NotificationsViewModel
import com.alfifi.tvtracker.feature.notifications.R

/**
 * Public entry point of the notification centre. The permission is requested from two places:
 * once at first launch (MainActivity.askForNotificationsOnce) and contextually here while the
 * tab is open; returning from system settings refreshes the banner through ON_RESUME.
 */
@Suppress("LongMethod") // the screen's wiring is the contract; splitting it would hide callbacks.
@Composable
fun NotificationsRoute(
    onMediaClick: (String, Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExplore: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    // Hoisted out of the feed and saveable so the list keeps its exact scroll position while the
    // route is off-screen (the settings screen is pushed on top of this tab) and across recreation.
    val feedListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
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

    val checkedNone = stringResource(R.string.notifications_checked_none)
    val checkedFailed = stringResource(R.string.notifications_checked_failed)
    val testPosted = stringResource(R.string.notifications_test_posted)
    val testDenied = stringResource(R.string.notifications_test_denied)
    val testFailed = stringResource(R.string.notifications_test_failed)
    val deleted = stringResource(R.string.notifications_deleted)
    val historyCleared = stringResource(R.string.notifications_history_cleared)
    val undo = stringResource(R.string.notifications_undo)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is NotificationsEvent.CheckFinished -> snackbarHostState.showSnackbar(
                    checkMessage(event.result, context, checkedNone, checkedFailed),
                )

                is NotificationsEvent.TestFinished -> snackbarHostState.showSnackbar(
                    testMessage(event.result, testPosted, testDenied, testFailed),
                )

                // The ViewModel holds the row for its undo window; the visible snackbar is shorter
                // so its "تراجع" is only offered while the delete is still cancellable.
                is NotificationsEvent.DeletePending -> {
                    if (snackbarHostState.offerUndo(deleted, undo)) viewModel.onUndoDelete(event.id)
                }

                NotificationsEvent.ClearPending -> {
                    if (snackbarHostState.offerUndo(historyCleared, undo)) viewModel.onUndoClear()
                }
            }
        }
    }

    NotificationsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        feedListState = feedListState,
        permissionGranted = permissionGranted,
        onBack = onBack,
        onOpenSettings = onOpenSettings,
        onOpenExplore = onOpenExplore,
        onRequestPermission = {
            if (NotificationPermissions.requiresRequest()) {
                permissionLauncher.launch(NotificationPermissions.PERMISSION)
            } else {
                NotificationPermissions.openSystemSettings(context)
            }
        },
        onOpenSystemSettings = { NotificationPermissions.openSystemSettings(context) },
        onFilterSelect = viewModel::onFilterSelect,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onClearSearch = viewModel::onClearSearch,
        onCheckNow = viewModel::onCheckNow,
        onRetry = viewModel::onRetry,
        onMarkAllRead = viewModel::onClearUnread,
        onClearInbox = viewModel::onClearInbox,
        onLoadMore = viewModel::onLoadMore,
        onOpen = { notification ->
            viewModel.onOpen(notification)
            val mediaId = notification.mediaId
            val mediaType = notification.mediaType
            // Without a type the id cannot be resolved safely (a series would open the movie
            // endpoint); the tap still marks the row read.
            if (mediaId != null && mediaType != null) {
                onMediaClick(mediaType, mediaId)
            }
        },
        onToggleRead = viewModel::onToggleRead,
        onDelete = { notification -> viewModel.onDelete(notification.id) },
        onSnooze = viewModel::onSnooze,
        onAction = viewModel::onAction,
        modifier = modifier,
    )
}

/** Shows the undo snackbar and reports whether the user chose "تراجع". */
private suspend fun SnackbarHostState.offerUndo(message: String, actionLabel: String): Boolean =
    showSnackbar(
        message = message,
        actionLabel = actionLabel,
        withDismissAction = true,
        duration = SnackbarDuration.Short,
    ) == SnackbarResult.ActionPerformed

private fun checkMessage(
    result: NotificationCheckResult,
    context: Context,
    none: String,
    failed: String,
): String = when (result) {
    is NotificationCheckResult.Success -> if (result.discovered == 0) {
        none
    } else {
        context.resources.getQuantityString(
            R.plurals.notifications_checked_some,
            result.discovered,
            result.discovered,
        )
    }

    NotificationCheckResult.Failed -> failed
}

private fun testMessage(
    result: TestNotificationResult,
    posted: String,
    denied: String,
    failed: String,
): String = when (result) {
    TestNotificationResult.Posted -> posted
    TestNotificationResult.NotAllowed -> denied
    TestNotificationResult.Failed -> failed
}
