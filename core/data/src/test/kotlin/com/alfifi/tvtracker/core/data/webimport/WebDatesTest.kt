package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * [WebDates] is the only translation between the web's `'yyyy-MM-dd'` date inputs and the app's
 * epoch millis. Two invariants decide whether a watched-date survives the trip: unreadable text
 * must become `null` (never an epoch accident that would move a streak), and whatever
 * [WebDates.formatDay] writes must be exactly the shape the web's date input reads back.
 */
class WebDatesTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    private val webDayFormat = Regex("""\d{4}-\d{2}-\d{2}""")

    /**
     * Local noon of [date], derived without going through [WebDates].
     *
     * Noon is the app's date-only convention (`WatchDateDialog`, `WatchLogScreen`): a midnight
     * anchor is only correct in the zone it was written in, so it would land on the previous
     * calendar day after a zone change and be exported back as that earlier date.
     */
    private fun dayStart(date: LocalDate): Long =
        LocalDateTime.of(date, LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()

    // ---- parseDay ----

    @Test
    fun `parseDay returns null for anything too short or blank to be a web date`() {
        assertThat(WebDates.parseDay(null)).isNull()
        assertThat(WebDates.parseDay("")).isNull()
        assertThat(WebDates.parseDay("   ")).isNull()
        // The web input always yields ten characters; shorter text is a time or a truncated paste.
        assertThat(WebDates.parseDay("2025-8-1")).isNull()
        assertThat(WebDates.parseDay("2025-08-1")).isNull()
        assertThat(WebDates.parseDay("12:30")).isNull()
    }

    @Test
    fun `parseDay anchors the day to the device zone`() {
        val day = requireNotNull(WebDates.parseDay("2025-08-13"))

        assertThat(day).isEqualTo(dayStart(LocalDate.of(2025, 8, 13)))
        val local = Instant.ofEpochMilli(day).atZone(zone)
        assertThat(local.toLocalDate()).isEqualTo(LocalDate.of(2025, 8, 13))
        assertThat(local.toLocalTime()).isEqualTo(LocalTime.NOON)
    }

    @Test
    fun `parseDay ignores the time part of an ISO timestamp`() {
        // `watched_date_*` never carries a time, but a hand-edited backup might.
        assertThat(WebDates.parseDay("2025-08-13T15:30:00Z"))
            .isEqualTo(WebDates.parseDay("2025-08-13"))
    }

    @Test
    fun `parseDay trims surrounding whitespace`() {
        assertThat(WebDates.parseDay("   2025-08-13   "))
            .isEqualTo(WebDates.parseDay("2025-08-13"))
    }

    @Test
    fun `parseDay rejects text that is not a calendar date`() {
        assertThat(WebDates.parseDay("not-a-date-text")).isNull()
        assertThat(WebDates.parseDay("2025-13-01T00:00:00Z")).isNull()
        assertThat(WebDates.parseDay("2025-08-32")).isNull()
        // 2025 is not a leap year — a wrong watched-date would move a streak.
        assertThat(WebDates.parseDay("2025-02-29")).isNull()
        assertThat(WebDates.parseDay("2024-02-29")).isEqualTo(dayStart(LocalDate.of(2024, 2, 29)))
    }

    @Test
    fun `parseDay output is exactly the day it was given`() {
        listOf("2025-08-13", "1999-12-31", "2024-02-29").forEach { day ->
            val parsed = requireNotNull(WebDates.parseDay(day))
            val local = Instant.ofEpochMilli(parsed).atZone(zone)
            assertThat(local.toLocalDate().toString()).isEqualTo(day)
            assertThat(local.toLocalTime()).isEqualTo(LocalTime.NOON)
        }
    }

    // ---- parseInstant ----

    @Test
    fun `parseInstant keeps the exact instant of a web timestamp`() {
        val expected = LocalDateTime.of(2025, 8, 13, 10, 30).toInstant(ZoneOffset.UTC).toEpochMilli()

        assertThat(WebDates.parseInstant("2025-08-13T10:30:00Z")).isEqualTo(expected)
        // Epoch zero is the zone-free exactness anchor.
        assertThat(WebDates.parseInstant("1970-01-01T00:00:00Z")).isEqualTo(0L)
    }

    @Test
    fun `parseInstant falls back to day semantics for date-only text`() {
        assertThat(WebDates.parseInstant("2025-08-13"))
            .isEqualTo(WebDates.parseDay("2025-08-13"))
    }

    @Test
    fun `parseInstant falls back to the date when only the time is broken`() {
        // Documented fallback: the day the user meant still survives a broken time part.
        assertThat(WebDates.parseInstant("2025-08-13T99:99:99Z"))
            .isEqualTo(WebDates.parseDay("2025-08-13"))
    }

    @Test
    fun `parseInstant rejects unreadable and blank text`() {
        assertThat(WebDates.parseInstant(null)).isNull()
        assertThat(WebDates.parseInstant("")).isNull()
        assertThat(WebDates.parseInstant("   ")).isNull()
        assertThat(WebDates.parseInstant("garbage-garbage")).isNull()
        // A bare epoch-millis string is not what the web writes; it must not become an instant.
        assertThat(WebDates.parseInstant("1755081000000")).isNull()
    }

    @Test
    fun `parseInstant trims surrounding whitespace`() {
        assertThat(WebDates.parseInstant("  2025-08-13T10:30:00Z  "))
            .isEqualTo(WebDates.parseInstant("2025-08-13T10:30:00Z"))
    }

    // ---- formatDay ----

    @Test
    fun `formatDay writes the shape the web date input reads back`() {
        val millis = dayStart(LocalDate.of(2025, 8, 13))

        val formatted = requireNotNull(WebDates.formatDay(millis))

        assertThat(formatted).isEqualTo("2025-08-13")
        assertThat(formatted).matches(webDayFormat.pattern)
    }

    @Test
    fun `formatDay never drifts to a neighbouring day inside the device zone`() {
        listOf(LocalTime.of(0, 30), LocalTime.of(12, 0), LocalTime.of(23, 30)).forEach { time ->
            val millis = LocalDateTime.of(LocalDate.of(2025, 8, 13), time)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()

            assertThat(WebDates.formatDay(millis)).isEqualTo("2025-08-13")
        }
    }

    @Test
    fun `formatDay of null is null`() {
        assertThat(WebDates.formatDay(null)).isNull()
    }

    @Test
    fun `a day survives the full round trip through the web format`() {
        listOf("2025-08-13", "1999-12-31", "2024-02-29").forEach { day ->
            val millis = requireNotNull(WebDates.parseDay(day))

            assertThat(WebDates.formatDay(millis)).isEqualTo(day)
        }
    }
}
