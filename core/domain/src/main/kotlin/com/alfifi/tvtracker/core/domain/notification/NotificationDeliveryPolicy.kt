package com.alfifi.tvtracker.core.domain.notification

import java.time.ZoneId

/**
 * Decides which inbox rows may leave the app as system notifications *right now*.
 *
 * The inbox is the source of truth: a row suppressed by quiet hours or the daily cap is still
 * visible in the centre and stays pending for a later run. This is the only place that combines
 * the master switch, per-kind switches, quiet hours and the daily cap — the worker and the manual
 * "check now" path therefore cannot disagree.
 */
object NotificationDeliveryPolicy {

    fun selectForDelivery(
        pending: List<InboxNotification>,
        preferences: NotificationPreferences,
        now: Long,
        zone: ZoneId,
        deliveredToday: Int,
    ): List<InboxNotification> {
        val remaining = (preferences.dailyLimit - deliveredToday).coerceAtLeast(0)
        return when {
            !preferences.enabled || preferences.isQuietAt(now, zone) -> emptyList()
            remaining == 0 -> emptyList()
            else -> deliverable(pending, preferences, remaining, now)
        }
    }

    private fun deliverable(
        pending: List<InboxNotification>,
        preferences: NotificationPreferences,
        remaining: Int,
        now: Long,
    ): List<InboxNotification> = pending
        .asSequence()
        .filter { preferences.isKindEnabled(it.kind) && !it.isSnoozed(now) }
        .sortedWith(
            compareByDescending<InboxNotification> { it.priority.weight }
                .thenByDescending { it.createdAt },
        )
        .take(remaining)
        .toList()
}
