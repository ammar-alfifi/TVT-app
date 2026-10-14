package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.NotificationChannel
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType

/** The channel tabs of the log: «الكل» plus one per delivery channel. */
enum class NotificationFilter(val channel: NotificationChannel?) {
    ALL(null),
    EPISODES(NotificationChannel.EPISODES),
    RECOMMENDATIONS(NotificationChannel.RECOMMENDATIONS),
    TRENDING(NotificationChannel.TRENDING),
}

/** Everything the notification centre renders. */
data class NotificationsUiState(
    val filter: NotificationFilter = NotificationFilter.ALL,
    val history: List<AppNotification> = emptyList(),
    val unreadCount: Int = 0,
    val settings: NotificationSettings = NotificationSettings(),
    val checking: Boolean = false,
) {

    val visible: List<AppNotification>
        get() = filter.channel?.let { channel -> history.filter { it.channel == channel } } ?: history

    val isEmpty: Boolean get() = visible.isEmpty()

    /** Unread count of one tab (the total for «الكل»). */
    fun unreadOf(filter: NotificationFilter): Int = filter.channel
        ?.let { channel -> history.count { !it.isRead && it.channel == channel } }
        ?: unreadCount
}

/** Types shown in the settings list, in catalog order. */
val SETTINGS_TYPES: List<NotificationType> = NotificationType.entries.filter {
    it != NotificationType.UNKNOWN
}
