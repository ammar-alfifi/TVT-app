package com.alfifi.tvtracker.core.domain.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class NotificationDeliveryPolicyTest {

    private val zone = ZoneOffset.UTC
    private val midnight = Instant.parse("2026-10-24T00:00:00Z").toEpochMilli()
    private val noon = Instant.parse("2026-10-24T12:00:00Z").toEpochMilli()
    private val night = Instant.parse("2026-10-24T23:00:00Z").toEpochMilli()

    private val defaults = NotificationPreferences()

    @Test
    fun `quiet hours suppress delivery but keep the row pending`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = listOf(item(1, NotificationKind.NEW_EPISODE)),
            preferences = defaults,
            now = night,
            zone = zone,
            deliveredToday = 0,
        )

        assertThat(selected).isEmpty()
    }

    @Test
    fun `outside quiet hours a normal row is delivered`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = listOf(item(1, NotificationKind.NEW_EPISODE)),
            preferences = defaults,
            now = noon,
            zone = zone,
            deliveredToday = 0,
        )

        assertThat(selected.map { it.id }).containsExactly(1L)
    }

    @Test
    fun `the daily cap limits how many rows leave`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = (1L..5L).map { item(it, NotificationKind.NEW_EPISODE) },
            preferences = defaults.copy(dailyLimit = 2),
            now = noon,
            zone = zone,
            deliveredToday = 1,
        )

        assertThat(selected).hasSize(1)
    }

    @Test
    fun `high priority rows win when the cap is tight`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = listOf(
                item(1, NotificationKind.NEW_EPISODE, NotificationPriority.NORMAL),
                item(2, NotificationKind.SEASON_PREMIERE, NotificationPriority.HIGH),
                item(3, NotificationKind.BACKLOG, NotificationPriority.LOW),
            ),
            preferences = defaults.copy(dailyLimit = 1),
            now = noon,
            zone = zone,
            deliveredToday = 0,
        )

        assertThat(selected.map { it.id }).containsExactly(2L)
    }

    @Test
    fun `a disabled kind never leaves the app`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = listOf(item(1, NotificationKind.FAVORITE_WORK)),
            preferences = defaults.copy(kinds = defaults.kinds + (NotificationKind.FAVORITE_WORK to false)),
            now = noon,
            zone = zone,
            deliveredToday = 0,
        )

        assertThat(selected).isEmpty()
    }

    @Test
    fun `the master switch wins over everything`() {
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = listOf(item(1, NotificationKind.NEW_EPISODE)),
            preferences = defaults.copy(enabled = false),
            now = noon,
            zone = zone,
            deliveredToday = 0,
        )

        assertThat(selected).isEmpty()
    }

    @Test
    fun `snoozed rows are skipped until they wake`() {
        val snoozed = item(1, NotificationKind.NEW_EPISODE).copy(snoozedUntil = noon + 1)

        assertThat(
            NotificationDeliveryPolicy.selectForDelivery(
                pending = listOf(snoozed),
                preferences = defaults,
                now = noon,
                zone = zone,
                deliveredToday = 0,
            ),
        ).isEmpty()
        assertThat(snoozed.isSnoozed(midnight)).isTrue()
    }

    @Test
    fun `preferences are clamped to safe bounds`() {
        val dirty = NotificationPreferences(
            dailyLimit = 999,
            scanIntervalHours = 0,
            quietHours = NotificationQuietHours(startMinute = -5, endMinute = 5000),
        ).sanitized()

        assertThat(dirty.dailyLimit).isEqualTo(MAX_DAILY_LIMIT)
        assertThat(dirty.scanIntervalHours).isEqualTo(MIN_SCAN_INTERVAL_HOURS)
        assertThat(dirty.quietHours.startMinute).isEqualTo(0)
        assertThat(dirty.quietHours.endMinute).isEqualTo(24 * 60 - 1)
    }

    private fun item(
        id: Long,
        kind: NotificationKind,
        priority: NotificationPriority = NotificationPriority.NORMAL,
    ): InboxNotification = InboxNotification(
        id = id,
        eventKey = "event_$id",
        kind = kind,
        title = "title",
        body = "body",
        mediaId = 1,
        mediaType = "tv",
        posterPath = null,
        priority = priority,
        createdAt = noon - id,
        readAt = null,
        snoozedUntil = null,
        deliveredAt = null,
        episode = null,
    )
}
