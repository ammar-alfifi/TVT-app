package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription

enum class NotificationFilter(val category: NotificationCategory?) {
    ALL(null),
    UNREAD(null),
    EPISODES(NotificationCategory.EPISODES),
    REMINDERS(NotificationCategory.REMINDERS),
    PEOPLE(NotificationCategory.PEOPLE),
    MILESTONES(NotificationCategory.MILESTONES),
}

data class NotificationsUiState(
    val filter: NotificationFilter = NotificationFilter.ALL,
    val items: List<InboxNotification> = emptyList(),
    val preferences: NotificationPreferences = NotificationPreferences(),
    val subscriptions: List<NotificationSubscription> = emptyList(),
    val checking: Boolean = false,
    val sendingTest: Boolean = false,
    /** False until the inbox has emitted once, so the empty state does not flash on entry. */
    val loaded: Boolean = false,
    /** Set when the inbox stream fails, so the screen shows a failure instead of an empty box. */
    val failed: Boolean = false,
) {
    val visible: List<InboxNotification>
        get() = when (filter) {
            NotificationFilter.ALL -> items
            NotificationFilter.UNREAD -> items.filterNot { it.isRead }
            else -> items.filter { it.category == filter.category }
        }

    val unreadCount: Int get() = items.count { !it.isRead }

    val isEmpty: Boolean get() = visible.isEmpty()

    fun unreadOf(filter: NotificationFilter): Int = when (filter) {
        NotificationFilter.ALL -> unreadCount
        NotificationFilter.UNREAD -> unreadCount
        else -> items.count { it.category == filter.category && !it.isRead }
    }
}
