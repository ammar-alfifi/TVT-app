package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * There is exactly one channel and its id is a stored contract: renaming it would orphan
 * every installed user's importance/vibration choice, so the literal is pinned here.
 * `ensure` itself needs a NotificationManager (instrumented territory); on the JVM its
 * pre-API-26 guard returns before any Android service is touched.
 */
class NotificationChannelsTest {

    @Test
    fun `the releases channel id is the stable stored literal`() {
        assertEquals("tvt_episode_updates_v1", NotificationChannels.RELEASES)
    }

    @Test
    fun `every kind posts to the one releases channel`() {
        NotificationKind.entries.forEach { kind ->
            assertEquals(NotificationChannels.RELEASES, NotificationChannels.forKind(kind))
        }
    }

    @Test
    fun `ensure is a no-op below the channel API instead of touching the manager`() {
        // Build.VERSION.SDK_INT is 0 in the unit-test stub, below O: this only proves the
        // guard short-circuits. Real channel creation is covered on an emulator, not here.
        NotificationChannels.ensure(FakeContext())
    }
}
