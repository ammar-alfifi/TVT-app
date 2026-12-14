package com.alfifi.tvtracker.core.notifications

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deliverability decision behind `NotificationPoster`: `notify()` returns normally even
 * when the system silently drops the post, so a missing channel and a user-blocked
 * (IMPORTANCE_NONE) channel must both read as not-delivered — the poster then returns no
 * `PostedNotification` and DeliveryWorker records FAILED instead of POSTED. A full poster
 * integration test would need a NotificationManager (Robolectric/instrumented territory);
 * this module's JVM tests have neither, so the pure decision is the pinned seam.
 */
class NotificationPosterTest {

    @Test
    fun `a missing channel is not deliverable`() {
        assertFalse(isChannelDeliverable(null))
    }

    @Test
    fun `a user-blocked channel is not deliverable`() {
        assertFalse(isChannelDeliverable(NotificationManager.IMPORTANCE_NONE))
    }

    @Test
    fun `a default-importance channel is deliverable`() {
        assertTrue(isChannelDeliverable(NotificationManager.IMPORTANCE_DEFAULT))
    }

    @Test
    fun `a lower but live importance is deliverable`() {
        assertTrue(isChannelDeliverable(NotificationManager.IMPORTANCE_LOW))
    }
}
