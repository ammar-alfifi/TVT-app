package com.alfifi.tvtracker.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The pure half of the exact-alarm backstop: which arm carries a delivery is decided by
 * the permission alone. The Android half ([ExactAlarmScheduler]'s AlarmManager calls)
 * needs a device or Robolectric, neither of which this module's unit tests use.
 */
class ExactAlarmSchedulerTest {

    @Test
    fun `a permitted exact alarm arms the exact timing`() {
        assertEquals(DeliveryTiming.EXACT, deliveryTiming(exactPermitted = true))
    }

    @Test
    fun `a refused exact alarm leaves WorkManager alone carrying delivery`() {
        assertEquals(DeliveryTiming.WORKMANAGER, deliveryTiming(exactPermitted = false))
    }
}
