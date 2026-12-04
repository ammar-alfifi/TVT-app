package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationTime
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** « delivered today » is counted from local midnight, so the cap resets at the user's hour. */
class LocalDayWindowTest {

    private val zone = ZoneId.of("Asia/Riyadh")
    private val localMidnight = Instant.parse("2026-10-23T21:00:00Z").toEpochMilli()

    @Test
    fun `an evening UTC instant opens the local day, not the UTC one`() {
        val eveningUtc = Instant.parse("2026-10-24T20:00:00Z").toEpochMilli()

        assertThat(NotificationTime.startOfLocalDay(eveningUtc, zone)).isEqualTo(localMidnight)
        assertThat(NotificationTime.startOfLocalDay(eveningUtc, ZoneId.of("UTC")))
            .isEqualTo(Instant.parse("2026-10-24T00:00:00Z").toEpochMilli())
    }

    @Test
    fun `a local midday maps to the same local midnight`() {
        val localNoon = Instant.parse("2026-10-24T09:00:00Z").toEpochMilli()

        assertThat(NotificationTime.startOfLocalDay(localNoon, zone)).isEqualTo(localMidnight)
    }
}
