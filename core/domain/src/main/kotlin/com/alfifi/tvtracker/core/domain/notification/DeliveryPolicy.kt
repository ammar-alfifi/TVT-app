package com.alfifi.tvtracker.core.domain.notification

import java.time.ZoneId

/**
 * The only place that combines the master switch, per-kind switches, snooze, quiet hours and the
 * daily cap. The worker and the manual check cannot disagree because neither computes this itself.
 */
object DeliveryPolicy {

    fun selectForDelivery(
        pending: List<InboxNotification>,
        preferences: NotificationPreferences,
        now: Long,
        zone: ZoneId,
        deliveredToday: Int,
    ): List<InboxNotification> {
        val remaining = (preferences.dailyLimit - deliveredToday).coerceAtLeast(0)
        val allowed = preferences.enabled && !preferences.isQuietAt(now, zone) && remaining > 0
        if (!allowed) return emptyList()
        return pending
            .asSequence()
            .filter { it.eventStatus == EventStatus.ACTIVE }
            .filter { it.deliveryStatus != DeliveryStatus.POSTED }
            .filter { preferences.isKindEnabled(it.kind) && !it.isSnoozed(now) }
            .sortedWith(
                compareByDescending<InboxNotification> { it.priority.weight }
                    .thenByDescending { it.occurredAt }
                    .thenBy { it.eventKey },
            )
            .take(remaining)
            .toList()
    }

    /** A failed publish is not a posted event and must not consume tomorrow's quota either. */
    fun countSuccessful(delivered: Collection<Long>, posted: Collection<Long>): Int =
        posted.count { it in delivered.toSet() }
}
