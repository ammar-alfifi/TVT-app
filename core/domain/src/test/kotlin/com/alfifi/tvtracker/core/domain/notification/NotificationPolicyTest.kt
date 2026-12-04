package com.alfifi.tvtracker.core.domain.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NotificationPolicyTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun `event identity ignores presentation and row ids`() {
        val first = EventKey.of("release", "tv:12:S2E4")
        val second = EventKey.of("release", "tv:12:S2E4")
        assertThat(first).isEqualTo(second)
        assertThat(first.value).doesNotContain("title")
    }

    @Test
    fun `quiet window crosses midnight and equal ends disable it`() {
        val quiet = QuietHours(startMinute = 22 * 60, endMinute = 8 * 60)
        val late = at("2026-01-05T23:00:00Z")
        val morning = at("2026-01-06T06:00:00Z")
        val noon = at("2026-01-06T13:00:00Z")
        assertThat(quiet.contains(late, zone)).isTrue()
        assertThat(quiet.contains(morning, zone)).isTrue()
        assertThat(quiet.contains(noon, zone)).isFalse()
        assertThat(quiet.copy(startMinute = 60, endMinute = 60).contains(late, zone)).isFalse()
    }

    @Test
    fun `local days and weeks are calendar based, not 24 hour arithmetic`() {
        val spring = at("2026-03-29T23:30:00Z")
        val next = NotificationTime.startOfNextLocalDay(spring, zone)
        assertThat(next - spring).isNotEqualTo(24 * 60 * 60 * 1000L)
        assertThat(NotificationTime.startOfLocalDay(next, zone)).isEqualTo(next)
        assertThat(NotificationTime.weekKey(next, zone)).isEqualTo("2026-03-30")
    }

    @Test
    fun `next delivery slot is the end of the quiet window`() {
        val preferences = NotificationPreferences()
        val now = at("2026-01-05T22:30:00Z")
        val slot = NotificationTime.nextDeliverySlot(preferences, now, zone)
        assertThat(slot).isNotNull()
        assertThat(preferences.isQuietAt(slot!!, zone)).isFalse()
    }

    @Test
    fun `delivery chooses priority then newest then key and leaves the rest pending`() {
        val now = at("2026-01-06T12:00:00Z")
        val preferences = NotificationPreferences(dailyLimit = 2)
        val pending = listOf(
            row("a", NotificationPriority.NORMAL, now - 1_000),
            row("b", NotificationPriority.HIGH, now - 5_000),
            row("c", NotificationPriority.NORMAL, now),
        )
        val chosen = DeliveryPolicy.selectForDelivery(pending, preferences, now, zone, 0)
        assertThat(chosen.map { it.eventKey }).containsExactly("b", "c").inOrder()
    }

    @Test
    fun `quiet hours keep the event in the centre without consuming the cap`() {
        val now = at("2026-01-05T22:30:00Z")
        val pending = listOf(row("a", NotificationPriority.NORMAL, now))
        assertThat(
            DeliveryPolicy.selectForDelivery(pending, NotificationPreferences(), now, zone, 0),
        ).isEmpty()
    }

    @Test
    fun `snoozed and disabled kinds are not delivered`() {
        val now = at("2026-01-06T12:00:00Z")
        val snoozed = row("a", NotificationPriority.NORMAL, now).copy(snoozedUntil = now + 1_000)
        val disabled = row("b", NotificationPriority.NORMAL, now).copy(
            kind = NotificationKind.WEEKLY_DIGEST,
        )
        assertThat(
            DeliveryPolicy.selectForDelivery(
                listOf(snoozed, disabled),
                NotificationPreferences(),
                now,
                zone,
                0,
            ),
        ).isEmpty()
    }

    private fun at(value: String): Long = Instant.parse(value).toEpochMilli()

    private fun row(key: String, priority: NotificationPriority, occurred: Long) = InboxNotification(
        id = key.hashCode().toLong(),
        eventKey = key,
        kind = NotificationKind.NEW_EPISODE,
        title = key,
        body = key,
        mediaId = null,
        mediaType = null,
        posterPath = null,
        priority = priority,
        occurredAt = occurred,
        readAt = null,
        snoozedUntil = null,
        deliveredAt = null,
        episode = null,
    )
}
