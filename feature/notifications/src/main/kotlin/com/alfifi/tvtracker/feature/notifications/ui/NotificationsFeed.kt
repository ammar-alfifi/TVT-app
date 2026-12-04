package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsEmptyKind
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState

private const val NEAR_END_DISTANCE = 4
private const val KEY_FAILED = "failed"
private const val KEY_EMPTY = "empty"
private const val KEY_EXPANDING = "expanding"

/**
 * The feed: skeleton, error or empty body, then day groups with sticky headers and a footer page
 * spinner. Reaching the last few rows asks the ViewModel for the next window.
 */
@Suppress("LongMethod") // one lazy list: states, sticky groups and the paging footer.
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NotificationsFeed(
    state: NotificationsUiState,
    listState: LazyListState,
    onRetry: () -> Unit,
    onOpen: (InboxNotification) -> Unit,
    onToggleRead: (InboxNotification) -> Unit,
    onDelete: (InboxNotification) -> Unit,
    onSnooze: (InboxNotification) -> Unit,
    onAction: (InboxNotification, NotificationAction) -> Unit,
    onLoadMore: () -> Unit,
    onOpenExplore: () -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = remember(state.items.firstOrNull()?.id, state.items.size) {
        System.currentTimeMillis()
    }
    val grouped = remember(state.visible, now) {
        state.visible.groupBy { notificationDayGroup(it.occurredAt, now) }
    }

    LoadMoreEffect(
        listState = listState,
        itemCount = state.items.size,
        visibleCount = state.visible.size,
        onLoadMore = onLoadMore,
    )

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvSpacing.sm,
            end = TvSpacing.sm,
            top = TvSpacing.xxs,
            bottom = TvSpacing.lg
        ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        when {
            state.failed -> item(key = KEY_FAILED) {
                NotificationsErrorState(onRetry = onRetry)
            }

            !state.loaded -> items(count = SKELETON_ROW_COUNT, key = { index -> "skeleton_$index" }) {
                NotificationSkeletonRow()
            }

            state.emptyKind != NotificationsEmptyKind.NONE -> item(key = KEY_EMPTY) {
                NotificationsEmptyState(
                    kind = state.emptyKind,
                    onOpenExplore = onOpenExplore,
                    onShowAll = onShowAll,
                )
            }

            else -> {
                NotificationDayGroup.entries.forEach { group ->
                    val rows = grouped[group].orEmpty()
                    if (rows.isNotEmpty()) {
                        stickyHeader(key = "header_${group.name}") {
                            NotificationDayHeader(group = group)
                        }
                        items(rows, key = { row -> row.id }) { row ->
                            NotificationSwipeRow(
                                item = row,
                                now = now,
                                onOpen = { onOpen(row) },
                                onToggleRead = { onToggleRead(row) },
                                onDelete = { onDelete(row) },
                                onSnooze = { onSnooze(row) },
                                onAction = { action -> onAction(row, action) },
                            )
                        }
                    }
                }
                if (state.expanding) {
                    item(key = KEY_EXPANDING) {
                        NotificationsExpandingFooter()
                    }
                }
            }
        }
    }
}

/** Asks for the next page when the last visible row sits within a few rows of the end. */
@Composable
private fun LoadMoreEffect(
    listState: LazyListState,
    itemCount: Int,
    visibleCount: Int,
    onLoadMore: () -> Unit,
) {
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, itemCount, visibleCount) {
        snapshotFlow { listState.layoutInfo }.collect { info ->
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@collect
            if (last >= info.totalItemsCount - NEAR_END_DISTANCE) latestOnLoadMore()
        }
    }
}
