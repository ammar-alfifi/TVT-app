package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository

/** Rows asked from the repository in one page; scrolling near the end asks for another. */
internal const val FEED_PAGE_SIZE = 40

/** Below this many visible rows the feed extends itself until the screen is filled. */
internal const val FEED_MIN_SCREENFUL = 8

internal const val SEARCH_DEBOUNCE_MILLIS = 300L

/** How long a delete (a row, or the whole history) can still be undone. */
internal const val UNDO_WINDOW_MILLIS = 5_000L

enum class NotificationFilter(val category: NotificationCategory?) {
    ALL(null),
    UNREAD(null),
    EPISODES(NotificationCategory.EPISODES),
    REMINDERS(NotificationCategory.REMINDERS),
    PEOPLE(NotificationCategory.PEOPLE),
    MILESTONES(NotificationCategory.MILESTONES),
}

/** The copy the empty slot shows, chosen from what the user is actually looking at. */
enum class NotificationsEmptyKind { NONE, NOTHING, FILTERED, CAUGHT_UP }

data class NotificationsUiState(
    val filter: NotificationFilter = NotificationFilter.ALL,
    val searchQuery: String = "",
    val items: List<InboxNotification> = emptyList(),
    val unreadCounts: NotificationUnreadCounts = NotificationUnreadCounts.EMPTY,
    /** Rows the user deleted but that are still recoverable through the snackbar. */
    val pendingDeletes: Set<Long> = emptySet(),
    /** True while "clear history" is waiting out its undo window; the feed reads as empty. */
    val pendingClear: Boolean = false,
    val windowSize: Int = FEED_PAGE_SIZE,
    val pageCap: Int = NotificationRepository.DEFAULT_INBOX_LIMIT,
    /** A page is in flight, so the footer shows its spinner. */
    val expanding: Boolean = false,
    val preferences: NotificationPreferences = NotificationPreferences(),
    val subscriptions: List<NotificationSubscription> = emptyList(),
    val checking: Boolean = false,
    val sendingTest: Boolean = false,
    /** False until the inbox has emitted once, so the empty state does not flash on entry. */
    val loaded: Boolean = false,
    /** Set when the inbox stream fails, so the screen shows a failure instead of an empty box. */
    val failed: Boolean = false,
) {
    /** Badge and chips read the repository counts API, never the loaded page. */
    val unreadCount: Int get() = unreadCounts.total

    val searching: Boolean get() = searchQuery.isNotBlank()

    val visible: List<InboxNotification>
        get() {
            if (pendingClear) return emptyList()
            val live = items.filterNot { it.id in pendingDeletes }
            return when (filter) {
                NotificationFilter.ALL -> live
                NotificationFilter.UNREAD -> live.filterNot { it.isRead }
                else -> live.filter { it.category == filter.category }
            }
        }

    val isEmpty: Boolean get() = visible.isEmpty()

    /** True while the loaded window was saturated and the repository may hold more rows. */
    val canLoadMore: Boolean
        get() = !failed && windowSize < pageCap && items.size >= windowSize

    /**
     * A sparse filter (or a thin search) would leave the screen half empty even though older
     * rows exist, so the next page is fetched on its own.
     */
    val needsAutoExtend: Boolean
        get() = loaded && !failed && !expanding && windowSize < pageCap &&
            items.size >= windowSize && visible.size < FEED_MIN_SCREENFUL

    val emptyKind: NotificationsEmptyKind
        get() = when {
            !isEmpty -> NotificationsEmptyKind.NONE
            pendingClear -> NotificationsEmptyKind.NONE
            searching -> NotificationsEmptyKind.FILTERED
            filter == NotificationFilter.UNREAD ->
                if (unreadCount == 0) NotificationsEmptyKind.CAUGHT_UP else NotificationsEmptyKind.FILTERED
            filter != NotificationFilter.ALL -> NotificationsEmptyKind.FILTERED
            items.isEmpty() -> NotificationsEmptyKind.NOTHING
            else -> NotificationsEmptyKind.FILTERED
        }

    fun unreadOf(filter: NotificationFilter): Int = when (filter) {
        NotificationFilter.ALL, NotificationFilter.UNREAD -> unreadCount
        else -> filter.category?.let { unreadCounts[it] } ?: 0
    }
}
