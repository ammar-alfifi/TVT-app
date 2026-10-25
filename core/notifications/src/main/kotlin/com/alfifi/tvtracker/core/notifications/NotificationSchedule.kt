package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription

/**
 * Scheduling and manual runs, hidden behind an interface so the screen and its tests do not know
 * WorkManager. The implementation owns: the periodic scan, the one-time "next airing" wake-up and
 * the forced check.
 */
interface NotificationSchedule {

    /** Reconciles all scheduled work with the current preferences and subscriptions. */
    fun sync(
        preferences: NotificationPreferences,
        subscriptions: List<NotificationSubscription>,
    )

    /** Cancels every scheduled check (master switch off). */
    fun cancel()

    /** Enqueues a forced scan and waits for its result. */
    suspend fun runCheckNow(): NotificationCheckResult
}
