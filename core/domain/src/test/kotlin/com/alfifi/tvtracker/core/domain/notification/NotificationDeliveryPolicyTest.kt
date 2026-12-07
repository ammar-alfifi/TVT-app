package com.alfifi.tvtracker.core.domain.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Trakt parity: one master switch and one delivery time. A release at T is delivered at
 * T - offset, and nothing is delivered while the switch is off.
 */
class NotificationDeliveryPolicyTest {

    private val release = 1_800_000_000_000L

    private fun pending(
        id: Long = 1,
        occurredAt: Long = release,
        status: EventStatus = EventStatus.ACTIVE,
    ) =
        PendingNotification(
            event = NotificationEvent(
                id = id,
                key = EventKey.of("episode", "tv:1:S1E1"),
                kind = NotificationKind.EPISODE_RELEASE,
                target = EventTarget(1, EventTarget.TV),
                payload = EventPayload.Episode(
                    episodeId = 1,
                    season = 1,
                    number = 1,
                    airAt = occurredAt,
                    showTitle = "Show",
                ),
                occurredAt = occurredAt,
                detectedAt = release,
                status = status,
            ),
        )

    @Test
    fun `on release delivers exactly at the air time`() {
        val preferences = NotificationPreferences(deliveryTime = DeliveryTime.ON_RELEASE)
        assertEquals(release, preferences.dueAt(release))
        assertTrue(DeliveryPolicy.selectForDelivery(pending().let(::listOf), preferences, release - 1).isEmpty())
        assertEquals(1, DeliveryPolicy.selectForDelivery(listOf(pending()), preferences, release).size)
    }

    @Test
    fun `before offsets move delivery earlier by their minutes`() {
        val cases = mapOf(
            DeliveryTime.BEFORE_30 to 30L,
            DeliveryTime.BEFORE_60 to 60L,
            DeliveryTime.BEFORE_180 to 180L,
        )
        cases.forEach { (time, minutes) ->
            val preferences = NotificationPreferences(deliveryTime = time)
            val due = release - minutes * 60_000L
            assertEquals(due, preferences.dueAt(release))
            assertTrue(DeliveryPolicy.selectForDelivery(listOf(pending()), preferences, due - 1).isEmpty())
            assertEquals(1, DeliveryPolicy.selectForDelivery(listOf(pending()), preferences, due).size)
        }
    }

    @Test
    fun `the master switch stops every delivery`() {
        val preferences = NotificationPreferences(enabled = false)
        assertTrue(DeliveryPolicy.selectForDelivery(listOf(pending()), preferences, release + 1).isEmpty())
    }

    @Test
    fun `a cancelled release is never delivered`() {
        val preferences = NotificationPreferences()
        val cancelled = pending(status = EventStatus.CANCELLED)
        assertTrue(DeliveryPolicy.selectForDelivery(listOf(cancelled), preferences, release + 1).isEmpty())
    }

    @Test
    fun `an already posted event is not delivered twice`() {
        val preferences = NotificationPreferences()
        val posted = pending().copy(status = DeliveryStatus.POSTED)
        assertTrue(DeliveryPolicy.selectForDelivery(listOf(posted), preferences, release + 1).isEmpty())
    }

    @Test
    fun `delivery keeps the earliest release first`() {
        val preferences = NotificationPreferences()
        val later = pending(id = 2, occurredAt = release + 10_000)
        val earlier = pending(id = 1, occurredAt = release - 10_000)
        val selected = DeliveryPolicy.selectForDelivery(listOf(later, earlier), preferences, release + 20_000)
        assertEquals(listOf(earlier.event.id, later.event.id), selected.map { it.event.id })
    }
}
