package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.R

private val PosterWidth = 56.dp
private val PosterHeight = 84.dp
private val RowShape = RoundedCornerShape(16.dp)
private val PosterShape = RoundedCornerShape(10.dp)
private const val POSTER_SCRIM_ALPHA = 0.15f

/**
 * Material3 resolves [SwipeToDismissBoxValue.StartToEnd] against the layout direction, so the
 * same mapping is correct in RTL: swipe toward the end edge toggles read, toward the start edge
 * deletes.
 *
 * The gesture is driven by [SwipeToDismissBoxState.settledValue] rather than by the composable's
 * `onDismiss` parameter: Material3 1.4.0 keys its internal effect on `(settledValue, onDismiss)`,
 * and a lambda created inline here is a new instance on every recomposition, so the read toggle's
 * own recomposition re-armed the callback while the box was still settled in a dismissed direction
 * and wrote `readAt` forever. `settledValue` changes exactly once per finished swipe, and
 * [SwipeToDismissBoxState.reset] returns the row to rest before it can change again.
 */
@Composable
internal fun NotificationSwipeRow(
    item: InboxNotification,
    now: Long,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    onSnooze: () -> Unit,
    onAction: (NotificationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    // Deliberately not rememberSwipeToDismissBoxState(): its saver stores `currentValue`, so a
    // deleted row that comes back (undo) was restored already settled in EndToStart and deleted
    // itself a second time while an identical snackbar hid the fact that undo had worked.
    val dismissState = remember {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold)
    }
    val latestToggleRead by rememberUpdatedState(onToggleRead)
    val latestDelete by rememberUpdatedState(onDelete)

    LaunchedEffect(dismissState.settledValue) {
        when (dismissState.settledValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                latestToggleRead()
                dismissState.reset()
            }

            SwipeToDismissBoxValue.EndToStart -> {
                latestDelete()
                dismissState.reset()
            }

            SwipeToDismissBoxValue.Settled -> Unit
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            SwipeRowBackground(
                direction = dismissState.dismissDirection,
                isRead = item.isRead,
            )
        },
    ) {
        NotificationRow(
            item = item,
            now = now,
            onOpen = onOpen,
            onToggleRead = onToggleRead,
            onDelete = onDelete,
            onSnooze = onSnooze,
            onAction = onAction,
        )
    }
}

@Composable
private fun SwipeRowBackground(
    direction: SwipeToDismissBoxValue,
    isRead: Boolean,
    modifier: Modifier = Modifier,
) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val deleting = direction == SwipeToDismissBoxValue.EndToStart
    val color = if (deleting) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (deleting) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val description = stringResource(
        if (deleting) R.string.notifications_delete else R.string.notifications_swipe_toggle,
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RowShape)
            .background(color)
            .padding(horizontal = TvSpacing.lg),
        contentAlignment = if (deleting) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Icon(
            imageVector = when {
                deleting -> Icons.Filled.Delete
                isRead -> Icons.Filled.MarkEmailUnread
                else -> Icons.Filled.Done
            },
            contentDescription = description,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun NotificationRow(
    item: InboxNotification,
    now: Long,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    onSnooze: () -> Unit,
    onAction: (NotificationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = remember(item) { item.actions() }
    val watched = actions.firstOrNull { it == NotificationAction.MARK_WATCHED }

    Surface(
        onClick = onOpen,
        color = if (item.isRead) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RowShape,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = TvSpacing.sm, top = 10.dp, end = TvSpacing.xxs, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                NotificationPoster(item = item)
                NotificationText(
                    item = item,
                    now = now,
                    modifier = Modifier.weight(1f),
                )
                NotificationOverflowMenu(
                    item = item,
                    actions = actions,
                    onToggleRead = onToggleRead,
                    onSnooze = onSnooze,
                    onDelete = onDelete,
                )
            }
            if (watched != null) {
                Row(modifier = Modifier.padding(start = TvSpacing.sm, end = TvSpacing.sm, bottom = 10.dp)) {
                    FilledTonalButton(onClick = { onAction(watched) }) {
                        Text(text = stringResource(R.string.notifications_action_watched))
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationOverflowMenu(
    item: InboxNotification,
    actions: List<NotificationAction>,
    onToggleRead: () -> Unit,
    onSnooze: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.notifications_more_actions),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(
                            if (item.isRead) {
                                R.string.notifications_menu_mark_unread
                            } else {
                                R.string.notifications_menu_mark_read
                            },
                        ),
                    )
                },
                onClick = {
                    menuOpen = false
                    onToggleRead()
                },
            )
            if (NotificationAction.SNOOZE in actions) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.notifications_action_snooze)) },
                    onClick = {
                        menuOpen = false
                        onSnooze()
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.notifications_delete)) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun NotificationPoster(item: InboxNotification, modifier: Modifier = Modifier) {
    val size = modifier.size(width = PosterWidth, height = PosterHeight)
    val mediaId = item.mediaId
    val mediaType = item.mediaType
    if (item.posterPath != null && mediaId != null && mediaType != null) {
        CoilAsyncPoster(
            path = item.posterPath,
            contentDescription = item.title,
            mediaType = mediaType,
            mediaId = mediaId,
            modifier = size.clip(PosterShape),
        )
    } else {
        val tint = item.category.tint()
        Box(
            modifier = size
                .clip(PosterShape)
                .background(tint.copy(alpha = POSTER_SCRIM_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.category.icon(),
                contentDescription = item.title,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationText(
    item: InboxNotification,
    now: Long,
    modifier: Modifier = Modifier,
) {
    val unreadLabel = stringResource(R.string.notifications_unread)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The dot opens the line it marks. At the far end it sat beside the overflow menu,
            // nowhere near the title it was supposed to distinguish.
            if (!item.isRead) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .semantics { contentDescription = unreadLabel },
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = item.body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.kind.label(),
                style = MaterialTheme.typography.labelSmall,
                color = item.category.tint(),
            )
            Text(
                text = stringResource(R.string.notifications_meta_separator),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = relativeTime(epochMillis = item.occurredAt, now = now),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
