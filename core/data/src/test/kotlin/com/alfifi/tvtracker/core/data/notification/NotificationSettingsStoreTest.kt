package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Device-local delivery choices against a real preferences DataStore in a temporary
 * directory (the [FakeContext] pattern): the defaults hold before anything is written,
 * an update round-trips both switches, and `clear` forgets the choices back to defaults.
 * These values are deliberately never part of a restored web payload.
 */
class NotificationSettingsStoreTest {

    private val store = DataStoreNotificationSettings(FakeContext())

    @Test
    fun `nothing written yet reads as the defaults`() = runBlocking {
        assertEquals(NotificationPreferences(), store.preferences.first())
    }

    @Test
    fun `both switches round-trip through storage`() = runBlocking {
        val chosen = NotificationPreferences(
            enabled = false,
            deliveryTime = DeliveryTime.BEFORE_180,
        )

        store.update(chosen)

        assertEquals(chosen, store.preferences.first())
    }

    @Test
    fun `a second update replaces the first instead of merging`() = runBlocking {
        store.update(NotificationPreferences(enabled = false, deliveryTime = DeliveryTime.BEFORE_30))
        store.update(NotificationPreferences(enabled = true, deliveryTime = DeliveryTime.ON_RELEASE))

        assertEquals(
            NotificationPreferences(enabled = true, deliveryTime = DeliveryTime.ON_RELEASE),
            store.preferences.first(),
        )
    }

    @Test
    fun `clear forgets the choices back to the defaults`() = runBlocking {
        store.update(NotificationPreferences(enabled = false, deliveryTime = DeliveryTime.BEFORE_60))

        store.clear()

        assertEquals(NotificationPreferences(), store.preferences.first())
    }
}
