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
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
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

    val checkedNone = stringResource(R.string.notifications_checked_none)
    val checkedFailed = stringResource(R.string.notifications_checked_failed)
    val testPosted = stringResource(R.string.notifications_test_posted)
    val testDenied = stringResource(R.string.notifications_test_denied)
    val testFailed = stringResource(R.string.notifications_test_failed)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is NotificationsEvent.CheckFinished -> when (val result = event.result) {
                    is NotificationCheckResult.Success -> if (result.discovered == 0) {
                        checkedNone
                    } else {
                        context.resources.getQuantityString(
                            R.plurals.notifications_checked_some,
                            result.discovered,
                            result.discovered,
                        )
                    }
                    NotificationCheckResult.Failed -> checkedFailed
                }
                is NotificationsEvent.TestFinished -> when (event.result) {
                    TestNotificationResult.Posted -> testPosted
                    TestNotificationResult.NotAllowed -> testDenied
                    TestNotificationResult.Failed -> testFailed
                }
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    NotificationsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        permissionGranted = permissionGranted,
        onBack = onBack,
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
        onRetry = viewModel::onRetry,
        onClearUnread = viewModel::onClearUnread,
        onClearInbox = viewModel::onClearInbox,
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
        onDelete = viewModel::onDelete,
        onAction = viewModel::onAction,
        onEnabledChange = viewModel::onEnabledChange,
        onToggleKind = viewModel::onToggleKind,
        onQuietToggle = viewModel::onQuietToggle,
        onQuietStartHour = viewModel::onQuietStartHour,
        onQuietEndHour = viewModel::onQuietEndHour,
        onDailyLimitChange = viewModel::onDailyLimitChange,
        onScanIntervalChange = viewModel::onScanIntervalChange,
        onSendTest = viewModel::onSendTest,
        modifier = modifier,
    )
}
