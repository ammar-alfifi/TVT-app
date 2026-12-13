package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * The Dexter: Resurrection regression, with the real numbers from both sources: TMDB lists the
 * Friday streaming drop under the Sunday linear date, and pinning that date to 20:00 Riyadh
 * announced the episode 57 hours after it was watchable. TVmaze's airstamp is the same episode's
 * actual air instant, so the precise date must win — while a stamp a whole week away (a shifted
 * numbering, not an early drop) must never be lent.
 */
class PreciseAirDateTest {

    private val zone = ZoneId.of("Asia/Riyadh")

    // S2E7 «Game On»: dropped Friday 2026-12-11, TMDB air_date 2026-12-13 (Sunday).
    private val stamp = "2026-12-11T12:00:00+00:00"
    private val tmdbDate = "2026-12-13"

    @Test
    fun `a corroborating TVmaze instant replaces the date-only TMDB date`() {
        val chosen = preciseAirDate(stamp, tmdbDate, zone)

        assertEquals(stamp, chosen)
        // The detector reads the chosen value back as an instant: Friday noon UTC
        // (15:00 in Riyadh), not the Sunday 20:00 the date-only pin produced.
        assertEquals(
            Instant.parse(stamp).toEpochMilli(),
            AirTimeFormatter.parseAirdate(chosen, zone),
        )
    }

    @Test
    fun `an instant a week away is a numbering shift, never lent`() {
        // The previous/next weekly episode's stamp against this episode's TMDB date.
        assertEquals(tmdbDate, preciseAirDate("2026-12-04T12:00:00+00:00", tmdbDate, zone))
        assertEquals(tmdbDate, preciseAirDate("2026-12-18T12:00:00+00:00", tmdbDate, zone))
    }

    @Test
    fun `without a TMDB date there is nothing to corroborate against`() {
        assertNull(preciseAirDate(stamp, null, zone))
        assertNull(preciseAirDate(null, null, zone))
    }

    @Test
    fun `without a usable stamp the TMDB date stands`() {
        assertEquals(tmdbDate, preciseAirDate(null, tmdbDate, zone))
        assertEquals(tmdbDate, preciseAirDate("junk", tmdbDate, zone))
    }

    @Test
    fun `only numbered regular-season episodes lend a stamp`() {
        val stamps = listOf(
            TvMazeEpisodeDto(season = 2, number = 7, airstamp = stamp),
            TvMazeEpisodeDto(season = 0, number = 1, airstamp = stamp),
            TvMazeEpisodeDto(season = 2, number = null, airstamp = stamp),
            TvMazeEpisodeDto(season = 2, number = 8, airstamp = " "),
            TvMazeEpisodeDto(season = null, number = 9, airstamp = stamp),
        ).airStampsByEpisode()

        assertEquals(mapOf((2 to 7) to stamp), stamps)
    }
}
