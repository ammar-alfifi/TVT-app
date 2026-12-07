package com.alfifi.tvtracker.core.domain.notification

/**
 * The two switches of the notifications tab, exactly as Trakt exposes them: a master switch and a
 * single delivery time. Device-local; never part of a restored web payload.
 */
data class NotificationPreferences(
    val enabled: Boolean = true,
    val deliveryTime: DeliveryTime = DeliveryTime.ON_RELEASE,
) {
    fun dueAt(occurredAt: Long): Long = deliveryTime.dueAt(occurredAt)

    fun isDue(occurredAt: Long, now: Long): Boolean = enabled && dueAt(occurredAt) <= now
}

/** The one place that decides whether a pending event may be delivered now. */
object DeliveryPolicy {

    fun selectForDelivery(
        pending: List<PendingNotification>,
        preferences: NotificationPreferences,
        now: Long,
    ): List<PendingNotification> {
        if (!preferences.enabled) return emptyList()
        return pending
            .filter { it.event.status == EventStatus.ACTIVE }
            .filter { it.status != DeliveryStatus.POSTED }
            .filter { preferences.isDue(it.event.occurredAt, now) }
            .sortedBy { it.event.occurredAt }
    }
}
