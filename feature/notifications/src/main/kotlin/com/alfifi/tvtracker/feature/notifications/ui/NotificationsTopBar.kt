package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState
import com.alfifi.tvtracker.feature.notifications.R

/**
 * The feed's bar: title with the unread badge, then search, settings and one overflow menu holding
 * the scan, mark-all-read and the (confirmable, undoable) clear-history command: five always-visible
 * icons left the title fighting for room, and three of them were idle most of the time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsTopBar(
    state: NotificationsUiState,
    searchOpen: Boolean,
    onSearchToggle: () -> Unit,
    onBack: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    onMarkAllRead: () -> Unit,
    onCheckNow: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.notifications_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.unreadCount > 0) {
                    UnreadBadge(count = state.unreadCount)
                }
            }
        },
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
            NotificationsTopBarActions(
                state = state,
                searchOpen = searchOpen,
                onSearchToggle = onSearchToggle,
                onOpenSettings = onOpenSettings,
                onMarkAllRead = onMarkAllRead,
                onCheckNow = onCheckNow,
                onRequestClear = onRequestClear,
            )
        },
    )
}

@Composable
private fun NotificationsTopBarActions(
    state: NotificationsUiState,
    searchOpen: Boolean,
    onSearchToggle: () -> Unit,
    onOpenSettings: () -> Unit,
    onMarkAllRead: () -> Unit,
    onCheckNow: () -> Unit,
    onRequestClear: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onSearchToggle) {
            Icon(
                imageVector = if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                contentDescription = stringResource(
                    if (searchOpen) R.string.notifications_search_close else R.string.notifications_search_open,
                ),
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.notifications_settings_screen_title),
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.notifications_more_actions),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                // The scan also runs on pull-to-refresh; this is the explicit control the settings
                // copy («زر «فحص الآن» يتحقق فوراً») names, kept by name inside the menu.
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.notifications_check_now)) },
                    leadingIcon = { Icon(imageVector = Icons.Filled.Refresh, contentDescription = null) },
                    enabled = !state.checking,
                    onClick = {
                        menuOpen = false
                        onCheckNow()
                    },
                )
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.notifications_mark_all_read)) },
                    leadingIcon = { Icon(imageVector = Icons.Filled.DoneAll, contentDescription = null) },
                    enabled = state.unreadCount > 0,
                    onClick = {
                        menuOpen = false
                        onMarkAllRead()
                    },
                )
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.notifications_clear)) },
                    enabled = state.items.isNotEmpty(),
                    onClick = {
                        menuOpen = false
                        onRequestClear()
                    },
                )
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.notifications_unread_badge, count.toString())
    Badge(
        modifier = modifier.semantics { contentDescription = description },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Text(text = count.toString(), style = MaterialTheme.typography.labelSmall)
    }
}

/** Full-width search field, kept under the bar so it never squeezes the actions at fontScale 1.3. */
@Composable
internal fun NotificationsSearchField(
    query: String,
    resultCount: Int,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xxs),
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        placeholder = { Text(text = stringResource(R.string.notifications_search_placeholder)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.notifications_search_clear),
                    )
                }
            }
        },
        supportingText = if (query.isBlank()) {
            null
        } else {
            {
                Text(
                    text = stringResource(
                        R.string.notifications_search_results,
                        resultCount.toString(),
                    ),
                )
            }
        },
    )
}
