@file:Suppress("LongMethod") // the screen wires one bar, one filter row and one feed.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationFilter
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState
import com.alfifi.tvtracker.feature.notifications.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun NotificationsContent(
    state: NotificationsUiState,
    snackbarHostState: SnackbarHostState,
    feedListState: LazyListState,
    permissionGranted: Boolean,
    onBack: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    onOpenExplore: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onFilterSelect: (NotificationFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onCheckNow: () -> Unit,
    onRetry: () -> Unit,
    onMarkAllRead: () -> Unit,
    onClearInbox: () -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (InboxNotification) -> Unit,
    onToggleRead: (InboxNotification) -> Unit,
    onDelete: (InboxNotification) -> Unit,
    onSnooze: (InboxNotification) -> Unit,
    onAction: (InboxNotification, NotificationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    fun closeSearchIfOpen() {
        if (searchOpen) {
            searchOpen = false
            onClearSearch()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            NotificationsTopBar(
                state = state,
                searchOpen = searchOpen,
                onSearchToggle = {
                    if (searchOpen) {
                        closeSearchIfOpen()
                    } else {
                        searchOpen = true
                    }
                },
                onBack = onBack,
                onOpenSettings = onOpenSettings,
                onMarkAllRead = onMarkAllRead,
                onCheckNow = onCheckNow,
                onRequestClear = { confirmClear = true },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (!permissionGranted) {
                PermissionBanner(
                    onRequestPermission = onRequestPermission,
                    onOpenSystemSettings = onOpenSystemSettings,
                    modifier = Modifier.padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xxs),
                )
            }
            if (searchOpen) {
                NotificationsSearchField(
                    query = state.searchQuery,
                    resultCount = state.visible.size,
                    onQueryChange = onSearchQueryChange,
                    onClear = onClearSearch,
                )
            }
            NotificationFilterRow(state = state, onFilterSelect = onFilterSelect)
            PullToRefreshBox(
                isRefreshing = state.checking,
                onRefresh = onCheckNow,
                modifier = Modifier.weight(1f),
            ) {
                NotificationsFeed(
                    state = state,
                    listState = feedListState,
                    onRetry = onRetry,
                    onOpen = onOpen,
                    onToggleRead = onToggleRead,
                    onDelete = onDelete,
                    onSnooze = onSnooze,
                    onAction = onAction,
                    onLoadMore = onLoadMore,
                    onOpenExplore = onOpenExplore,
                    onShowAll = {
                        closeSearchIfOpen()
                        onFilterSelect(NotificationFilter.ALL)
                    },
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(text = stringResource(R.string.notifications_clear_title)) },
            text = { Text(text = stringResource(R.string.notifications_clear_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearInbox()
                    },
                ) {
                    Text(text = stringResource(R.string.notifications_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(text = stringResource(R.string.notifications_cancel))
                }
            },
        )
    }
}

@Composable
private fun PermissionBanner(
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsOff,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.notifications_permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = stringResource(R.string.notifications_permission_message),
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                Button(onClick = onRequestPermission) {
                    Text(text = stringResource(R.string.notifications_permission_grant))
                }
                TextButton(onClick = onOpenSystemSettings) {
                    Text(text = stringResource(R.string.notifications_permission_settings))
                }
            }
        }
    }
}
