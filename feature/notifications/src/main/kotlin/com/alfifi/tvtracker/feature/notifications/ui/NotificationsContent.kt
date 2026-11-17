@file:Suppress("TooManyFunctions") // one cohesive screen: bar, banner, filters, rows, settings.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.feature.notifications.NotificationFilter
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState
import com.alfifi.tvtracker.feature.notifications.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsContent(
    state: NotificationsUiState,
    snackbarHostState: SnackbarHostState,
    permissionGranted: Boolean,
    onBack: (() -> Unit)?,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onFilterSelect: (NotificationFilter) -> Unit,
    onCheckNow: () -> Unit,
    onRetry: () -> Unit,
    onClearUnread: () -> Unit,
    onClearInbox: () -> Unit,
    onOpen: (InboxNotification) -> Unit,
    onDelete: (Long) -> Unit,
    onAction: (InboxNotification, NotificationAction) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartHour: (Int) -> Unit,
    onQuietEndHour: (Int) -> Unit,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    onSendTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            NotificationsTopBar(
                state = state,
                onBack = onBack,
                onCheckNow = onCheckNow,
                onClearUnread = onClearUnread,
                onClearInbox = { confirmClear = true },
            )
        },
    ) { padding ->
        NotificationsList(
            state = state,
            permissionGranted = permissionGranted,
            onRequestPermission = onRequestPermission,
            onOpenSystemSettings = onOpenSystemSettings,
            onFilterSelect = onFilterSelect,
            onRetry = onRetry,
            onOpen = onOpen,
            onDelete = onDelete,
            onAction = onAction,
            onEnabledChange = onEnabledChange,
            onToggleKind = onToggleKind,
            onQuietToggle = onQuietToggle,
            onQuietStartHour = onQuietStartHour,
            onQuietEndHour = onQuietEndHour,
            onDailyLimitChange = onDailyLimitChange,
            onScanIntervalChange = onScanIntervalChange,
            onSendTest = onSendTest,
            modifier = Modifier.padding(padding),
        )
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

@Suppress("LongMethod") // one lazy list: banner, filters, rows and the settings card.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsList(
    state: NotificationsUiState,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onFilterSelect: (NotificationFilter) -> Unit,
    onRetry: () -> Unit,
    onOpen: (InboxNotification) -> Unit,
    onDelete: (Long) -> Unit,
    onAction: (InboxNotification, NotificationAction) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartHour: (Int) -> Unit,
    onQuietEndHour: (Int) -> Unit,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    onSendTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = remember(state.items.firstOrNull()?.id, state.items.size) {
        System.currentTimeMillis()
    }
    val grouped = remember(state.visible, now) {
        state.visible.groupBy { notificationDayGroup(it.createdAt, now) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!permissionGranted) {
            item(key = KEY_PERMISSION) {
                PermissionBanner(
                    onRequestPermission = onRequestPermission,
                    onOpenSystemSettings = onOpenSystemSettings,
                )
            }
        }
        item(key = KEY_FILTERS) {
            FilterRow(state = state, onFilterSelect = onFilterSelect)
        }
        if (state.failed) {
            item(key = KEY_FAILED) { FailedState(onRetry = onRetry) }
        } else if (!state.loaded) {
            item(key = KEY_LOADING) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.isEmpty) {
            item(key = KEY_EMPTY) { EmptyState(filter = state.filter) }
        } else {
            NotificationDayGroup.entries.forEach { group ->
                val rows = grouped[group].orEmpty()
                if (rows.isNotEmpty()) {
                    item(key = "header_${group.name}") { DayHeader(group = group) }
                    items(rows, key = { item -> item.id }) { item ->
                        NotificationRow(
                            item = item,
                            now = now,
                            onClick = { onOpen(item) },
                            onDelete = { onDelete(item.id) },
                            onAction = { action -> onAction(item, action) },
                        )
                    }
                }
            }
        }
        item(key = KEY_SETTINGS) {
            NotificationSettingsCard(
                preferences = state.preferences,
                subscriptionCount = state.subscriptions.size,
                sendingTest = state.sendingTest,
                onEnabledChange = onEnabledChange,
                onToggleKind = onToggleKind,
                onQuietToggle = onQuietToggle,
                onQuietStartHour = onQuietStartHour,
                onQuietEndHour = onQuietEndHour,
                onDailyLimitChange = onDailyLimitChange,
                onScanIntervalChange = onScanIntervalChange,
                onSendTest = onSendTest,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsTopBar(
    state: NotificationsUiState,
    onBack: (() -> Unit)?,
    onCheckNow: () -> Unit,
    onClearUnread: () -> Unit,
    onClearInbox: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = { Text(text = stringResource(R.string.notifications_title)) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.notifications_back),
                    )
                }
            }
        },
        actions = {
            if (state.checking) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .size(20.dp),
                )
            } else {
                IconButton(onClick = onCheckNow) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.notifications_check_now),
                    )
                }
            }
            IconButton(onClick = onClearUnread, enabled = state.unreadCount > 0) {
                Icon(
                    imageVector = Icons.Filled.DoneAll,
                    contentDescription = stringResource(R.string.notifications_mark_all_read),
                )
            }
            IconButton(onClick = onClearInbox, enabled = state.items.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Filled.DeleteSweep,
                    contentDescription = stringResource(R.string.notifications_clear),
                )
            }
        },
    )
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.notifications_permission_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.notifications_permission_message),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(
    state: NotificationsUiState,
    onFilterSelect: (NotificationFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NotificationFilter.entries.forEach { filter ->
            val unread = state.unreadOf(filter)
            FilterChip(
                selected = state.filter == filter,
                onClick = { onFilterSelect(filter) },
                label = {
                    Text(
                        text = if (unread > 0) "${filter.label()} ($unread)" else filter.label(),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

@Composable
private fun EmptyState(filter: NotificationFilter, modifier: Modifier = Modifier) {
    val title = if (filter == NotificationFilter.ALL) {
        stringResource(R.string.notifications_empty_all)
    } else {
        stringResource(R.string.notifications_empty_filter)
    }
    TvStateSection(
        title = title,
        description = stringResource(R.string.notifications_empty_desc),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 32.dp),
    )
}

@Composable
private fun FailedState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.notifications_inbox_failed),
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.notifications_inbox_retry))
        }
    }
}

@Composable
private fun DayHeader(group: NotificationDayGroup, modifier: Modifier = Modifier) {
    Text(
        text = group.label(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun NotificationRow(
    item: InboxNotification,
    now: Long,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onAction: (NotificationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = remember(item.kind) { item.actions() }

    Surface(
        onClick = onClick,
        color = if (item.isRead) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NotificationThumb(item = item)
                NotificationBody(item = item, now = now, modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.notifications_delete),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (actions.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    actions.forEach { action ->
                        TextButton(onClick = { onAction(action) }) {
                            Text(
                                text = when (action) {
                                    NotificationAction.MARK_WATCHED ->
                                        stringResource(R.string.notifications_action_watched)
                                    NotificationAction.SNOOZE ->
                                        stringResource(R.string.notifications_action_snooze)
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationThumb(item: InboxNotification, modifier: Modifier = Modifier) {
    if (item.posterPath != null && item.mediaId != null && item.mediaType != null) {
        CoilAsyncPoster(
            path = item.posterPath,
            contentDescription = null,
            mediaType = item.mediaType,
            mediaId = item.mediaId,
            modifier = modifier
                .size(width = 52.dp, height = 76.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else {
        val tint = item.category.tint()
        Box(
            modifier = modifier
                .size(44.dp)
                .background(tint.copy(alpha = CHANNEL_SCRIM_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.category.icon(),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun NotificationBody(item: InboxNotification, now: Long, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!item.isRead) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
        Text(
            text = item.body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = item.kind.label(),
                style = MaterialTheme.typography.labelSmall,
                color = item.category.tint(),
            )
            Text(
                text = relativeTime(epochMillis = item.createdAt, now = now),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val CHANNEL_SCRIM_ALPHA = 0.15f
private const val KEY_PERMISSION = "permission"
private const val KEY_FILTERS = "filters"
private const val KEY_LOADING = "loading"
private const val KEY_FAILED = "failed"
private const val KEY_EMPTY = "empty"
private const val KEY_SETTINGS = "settings"
