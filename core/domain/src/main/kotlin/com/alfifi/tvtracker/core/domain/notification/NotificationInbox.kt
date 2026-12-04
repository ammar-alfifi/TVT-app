package com.alfifi.tvtracker.core.domain.notification

/**
 * What a surface renders: the event plus its local inbox and delivery state. Copy is produced by
 * [NotificationRenderer] from the event and the *current* resources, never stored as event truth.
 */
data class InboxNotification(
    val id: Long,
    val eventKey: String,
    val kind: NotificationKind,
    val title: String,
    val body: String,
    val mediaId: Long?,
    val mediaType: String?,
    val posterPath: String?,
    val priority: NotificationPriority = NotificationPriority.NORMAL,
    val occurredAt: Long = 0L,
    val readAt: Long? = null,
    val snoozedUntil: Long? = null,
    val deliveredAt: Long? = null,
    val episode: EpisodeRef? = null,
    val deliveryStatus: DeliveryStatus = if (deliveredAt != null) DeliveryStatus.POSTED else DeliveryStatus.PENDING,
    val androidId: Int? = null,
    val eventStatus: EventStatus = EventStatus.ACTIVE,
    val legacy: Boolean = false,
) {
    val category: NotificationCategory get() = kind.category
    val isRead: Boolean get() = readAt != null

    fun isSnoozed(now: Long): Boolean = snoozedUntil != null && snoozedUntil > now

    /** Only a released episode with a concrete target supports the watch-log write. */
    val canMarkWatched: Boolean
        get() = kind.canMarkWatched && eventStatus == EventStatus.ACTIVE &&
            (episode?.released == true) && mediaId != null && mediaType == TV

    fun actions(): List<NotificationAction> = buildList {
        if (canMarkWatched) add(NotificationAction.MARK_WATCHED)
        if (kind != NotificationKind.ACHIEVEMENT && kind != NotificationKind.TEST) {
            add(NotificationAction.SNOOZE)
        }
    }

    private companion object {
        const val TV = "tv"
    }
}

/** The episode facts a "mark watched" action needs; no translated text lives here. */
data class EpisodeRef(
    val id: Long,
    val title: String?,
    val season: Int,
    val number: Int,
    val seasonTotal: Int?,
    val released: Boolean = true,
)

/** Unread rows per category, from one SQL query rather than from the loaded page. */
data class NotificationUnreadCounts(
    val byCategory: Map<NotificationCategory, Int> = emptyMap(),
) {
    val total: Int get() = byCategory.values.sum()

    operator fun get(category: NotificationCategory): Int = byCategory[category] ?: 0

    companion object {
        val EMPTY = NotificationUnreadCounts()
    }
}
