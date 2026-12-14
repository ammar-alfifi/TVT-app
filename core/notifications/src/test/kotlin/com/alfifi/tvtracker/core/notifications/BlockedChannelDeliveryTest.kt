package com.alfifi.tvtracker.core.notifications

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Blocked-channel proof (Phase 8c): a real — shadowed — [NotificationManager] whose
 * releases channel sits at `IMPORTANCE_NONE` must make [NotificationPoster.publish]
 * return no posted group, while `canPost()` itself stays true (permission granted,
 * notifications enabled) so the empty result is the channel block and nothing else.
 * [NotificationPosterTest] pins the pure decision; this pins the framework boundary
 * the decision exists for: `notify()` would return normally on a blocked channel, so
 * only the deliverability check keeps the group out of the posted list (and therefore
 * out of the worker's delivered marking, claimed-minus-posted → failed).
 *
 * Worker-level note: `DeliveryWorker.doWork()` first calls `NotificationChannels.ensure()`,
 * and Robolectric's shadow *updates* a channel's importance on re-creation where the
 * framework keeps the original importance — so the worker chain cannot be driven
 * truthfully under the shadow. The poster half proven here is the link that touches
 * the platform; the worker's claimed-minus-posted mapping is plain set subtraction.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BlockedChannelDeliveryTest {

    @Test
    fun `a user-blocked releases channel posts nothing while posting is permitted`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Shadows.shadowOf(context.applicationContext as Application)
            .grantPermissions(NotificationPermissions.PERMISSION)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationChannels.RELEASES,
                "Releases",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )
        assertEquals(
            NotificationManager.IMPORTANCE_NONE,
            manager.getNotificationChannel(NotificationChannels.RELEASES).importance,
        )

        val poster = NotificationPoster(context, fakeRenderer)
        assertTrue(poster.canPost())

        val posted = poster.publish(listOf(pendingEpisode(id = 1, occurredAt = 1_700_000_000_000L)))

        assertTrue(posted.isEmpty())
    }
}
