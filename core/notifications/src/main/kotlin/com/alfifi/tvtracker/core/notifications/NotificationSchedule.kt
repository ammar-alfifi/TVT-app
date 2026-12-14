package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences

/** Scheduling hidden behind an interface so the screen and its tests never see WorkManager. */
interface NotificationSchedule {
    fun sync(preferences: NotificationPreferences)

    fun cancel()

    suspend fun runCheckNow(): NotificationCheckResult

    /** Delivery is local: it runs exactly when a release becomes due under the chosen offset. */
    fun scheduleDelivery(at: Long) = Unit

    /**
     * Whether an exact alarm may additionally arm the delivery. Defaults to permitted so
     * fakes and minimal implementations need nothing; the real schedule delegates to the
     * system check, and the screen surfaces reduced precision when this is false.
     */
    fun exactAlarmsPermitted(): Boolean = true
}
