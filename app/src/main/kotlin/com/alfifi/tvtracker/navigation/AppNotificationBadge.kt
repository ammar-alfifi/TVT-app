package com.alfifi.tvtracker.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.notifications.AppNotificationViewModel

/**
 * App-level notification effects: exposes the unread count for the bottom-bar badge and marks the
 * notification a tap came from as read (`notif_id`, the web's `checkUrlForNotifId`).
 */
@Composable
internal fun rememberUnreadNotificationCount(
    deepLinkRequest: DeepLinkRequest?,
    viewModel: AppNotificationViewModel = hiltViewModel(),
): Int {
    LaunchedEffect(deepLinkRequest?.token) {
        deepLinkRequest?.uri?.let(::deepLinkNotificationId)?.let(viewModel::markRead)
    }

    val unread by viewModel.unreadCount.collectAsStateWithLifecycle()
    return unread
}
