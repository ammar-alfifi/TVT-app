package com.alfifi.tvtracker.core.domain.format

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class AirTimeFormatterTest {

    @Test
    fun `a date-only airdate is pinned to eight in the evening local time`() {
        val millis = AirTimeFormatter.parseAirdate("2026-10-05", ZONE)

        assertThat(millis).isNotNull()
        assertThat(AirTimeFormatter.localDate(millis!!, ZONE).toString()).isEqualTo("2026-10-05")
    }

    @Test
    fun `an instant airdate keeps its own time`() {
        val millis = AirTimeFormatter.parseAirdate("2026-10-05T09:30:00Z", ZONE)

        assertThat(millis).isEqualTo(Instant.parse("2026-10-05T09:30:00Z").toEpochMilli())
    }

    @Test
    fun `a local date-time without a zone is read in the user zone`() {
        val millis = AirTimeFormatter.parseAirdate("2026-10-05T09:30:00", ZONE)

        assertThat(millis).isEqualTo(
            LocalDateTime.parse("2026-10-05T09:30:00").atZone(ZONE).toInstant().toEpochMilli(),
        )
    }

    @Test
    fun `unparseable and blank airdates yield null`() {
        assertThat(AirTimeFormatter.parseAirdate(null, ZONE)).isNull()
        assertThat(AirTimeFormatter.parseAirdate("", ZONE)).isNull()
        assertThat(AirTimeFormatter.parseAirdate("soon", ZONE)).isNull()
    }

    @Test
    fun `local date of an instant follows the zone`() {
        val millis = Instant.parse("2026-10-14T21:30:00Z").toEpochMilli()

        assertThat(AirTimeFormatter.localDate(millis, ZONE).toString()).isEqualTo("2026-10-15")
        assertThat(AirTimeFormatter.localDate(millis, ZoneId.of("UTC")).toString()).isEqualTo("2026-10-14")
    }

    @Test
    fun `the airing suffix carries the formatted local date`() {
        val millis = Instant.parse("2026-10-05T17:00:00Z").toEpochMilli()

        val suffix = AirTimeFormatter.suffix(millis, ZONE)

        assertThat(suffix).startsWith("\nالموعد: ")
        assertThat(suffix).contains("أكتوبر")
    }

    @Test
    fun `no air time means no suffix`() {
        assertThat(AirTimeFormatter.suffix(null, ZONE)).isEmpty()
    }

    @Test
    fun `day key is a stable sortable date`() {
        val millis = Instant.parse("2026-10-14T21:30:00Z").toEpochMilli()

        assertThat(AirTimeFormatter.dayKey(millis, ZONE)).isEqualTo("2026-10-15")
    }

    private companion object {
        val ZONE: ZoneId = ZoneId.of("Asia/Riyadh")
    }
}
