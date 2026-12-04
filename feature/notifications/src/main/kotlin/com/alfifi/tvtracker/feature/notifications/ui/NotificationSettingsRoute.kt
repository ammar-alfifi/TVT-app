package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.feature.notifications.NotificationsEvent
import com.alfifi.tvtracker.feature.notifications.NotificationsViewModel
import com.alfifi.tvtracker.feature.notifications.R
import kotlinx.coroutines.launch

/**
 * The settings destination of the notifications tab. It reads the same [NotificationsViewModel]
 * surface as the feed (one repository, one preferences store) and owns its own snackbar host:
 * test-notification results and the followed-works undo both surface here.
 */
@Suppress("LongMethod") // the screen's wiring is the contract; splitting it would hide callbacks.
@Composable
fun NotificationSettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Captured in composition: the collectors below run outside composition.
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val checkedNone = stringResource(R.string.notifications_checked_none)
    val checkedFailed = stringResource(R.string.notifications_checked_failed)
    val testPosted = stringResource(R.string.notifications_test_posted)
    val testDenied = stringResource(R.string.notifications_test_denied)
    val testFailed = stringResource(R.string.notifications_test_failed)
    val undoLabel = stringResource(R.string.notifications_settings_undo)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is NotificationsEvent.CheckFinished -> when (val result = event.result) {
                    is NotificationCheckResult.Success -> when {
                        result.failed > 0 -> resources.getString(
                            R.string.notifications_checked_partial,
                            result.discovered,
                            result.failed,
                        )
                        result.discovered == 0 -> checkedNone
                        else -> resources.getQuantityString(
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
                // The settings screen never deletes rows or clears the feed.
                is NotificationsEvent.DeletePending, NotificationsEvent.ClearPending -> return@collect
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    NotificationSettingsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onEnabledChange = viewModel::onEnabledChange,
        onToggleKind = viewModel::onToggleKind,
        onQuietToggle = viewModel::onQuietToggle,
        onQuietStartMinute = viewModel::onQuietStartMinute,
        onQuietEndMinute = viewModel::onQuietEndMinute,
        onDailyLimitChange = viewModel::onDailyLimitChange,
        onScanIntervalChange = viewModel::onScanIntervalChange,
        onSendTest = viewModel::onSendTest,
        onMuteSubscription = viewModel::onSubscriptionMute,
        onUnfollow = { subscription ->
            viewModel.onUnfollow(subscription)
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(
                        R.string.notifications_settings_unfollowed,
                        subscription.title,
                    ),
                    actionLabel = undoLabel,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.onRestoreSubscription(subscription)
                }
            }
        },
        modifier = modifier,
    )
}
