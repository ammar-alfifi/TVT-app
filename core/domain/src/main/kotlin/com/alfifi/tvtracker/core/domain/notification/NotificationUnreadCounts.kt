package com.alfifi.tvtracker.core.domain.notification

/**
 * Unread inbox rows grouped by [NotificationCategory], for the centre's per-tab badges.
 *
 * Only categories that actually have unread rows are present; [get] answers `0` for the rest, so a
 * surface can render every tab without filling the map in first. [total] is the same number the
 * bottom-bar badge shows, restricted to the same visible rows.
 */
data class NotificationUnreadCounts(
    val byCategory: Map<NotificationCategory, Int> = emptyMap(),
) {
    val total: Int get() = byCategory.values.sum()

    operator fun get(category: NotificationCategory): Int = byCategory[category] ?: 0

    companion object {
        val EMPTY = NotificationUnreadCounts()
    }
}
