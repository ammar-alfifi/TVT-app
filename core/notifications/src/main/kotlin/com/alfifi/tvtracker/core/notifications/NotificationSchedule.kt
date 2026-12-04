package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences

/** Scheduling hidden behind an interface so the screen and its tests never see WorkManager. */
interface NotificationSchedule {
    fun sync(preferences: NotificationPreferences, follows: List<FollowedTitle>)

    fun cancel()

    suspend fun runCheckNow(): NotificationCheckResult

    /** Delivery is local: no network, and it resumes exactly when a quiet window or snooze ends. */
    fun scheduleDelivery(at: Long) = Unit
}
