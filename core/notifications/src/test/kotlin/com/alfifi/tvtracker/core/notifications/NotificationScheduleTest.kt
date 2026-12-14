package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import org.junit.Assert.assertTrue
import org.junit.Test

/** A schedule that implements only the abstract members and relies on every default. */
private class MinimalSchedule : NotificationSchedule {
    override fun sync(preferences: NotificationPreferences) = Unit

    override fun cancel() = Unit

    override suspend fun runCheckNow(): NotificationCheckResult = NotificationCheckResult.Failed
}

/**
 * The interface default is part of the contract: screens, workers' fakes and tests decide
 * delivery timing through [NotificationSchedule.scheduleDelivery] without ever seeing
 * WorkManager, so the default must be a safe no-op rather than an unimplemented hole.
 * (WorkManagerNotificationSchedule's own enqueue/cancel paths need a real WorkManager
 * database and are not JVM-testable as-is — see the module report.)
 */
class NotificationScheduleTest {

    @Test
    fun `the default scheduleDelivery is a no-op for implementations that do not override it`() {
        MinimalSchedule().scheduleDelivery(at = 123L)
    }

    @Test
    fun `the default exactAlarmsPermitted is true for implementations that do not override it`() {
        assertTrue(MinimalSchedule().exactAlarmsPermitted())
    }
}
