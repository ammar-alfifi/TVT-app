package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationCopy
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The renderer's context-free decisions: no events render as empty copy (never a stray
 * title from a previous notification), and every kind resolves to the one releases channel.
 *
 * The non-empty copy paths (episode range, movie, test) call `Context.getString`, which is
 * final and backed by stubbed `Resources` on the JVM — they cannot be exercised here
 * without Robolectric or an emulator, so they are deliberately not faked with a mock.
 */
class AndroidNotificationRendererTest {

    private val renderer = AndroidNotificationRenderer(FakeContext())

    @Test
    fun `no events render as empty copy`() {
        assertEquals(NotificationCopy(title = "", body = ""), renderer.copy(emptyList()))
    }

    @Test
    fun `every kind resolves to the releases channel`() {
        NotificationKind.entries.forEach { kind ->
            assertEquals(NotificationChannels.RELEASES, renderer.channel(kind))
        }
    }
}
