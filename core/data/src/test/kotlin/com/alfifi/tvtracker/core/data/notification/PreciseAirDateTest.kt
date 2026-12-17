package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.resolver.airKey
import com.alfifi.tvtracker.core.data.resolver.reconcileAirDate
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
 * announced the episode 57 hours after it was watchable. TVmaze carries the same episode's actual
 * air instant, so the precise value wins — while a stamp a whole week away (a shifted numbering,
 * not an early drop) must never be lent.
 */
class PreciseAirDateTest {

    private val zone = ZoneId.of("Asia/Riyadh")

    // S2E7 «Game On»: dropped Friday 2026-12-11, TMDB air_date 2026-12-13 (Sunday).
    private val stamp = "2026-12-11T12:00:00+00:00"
    private val airdate = "2026-12-11"
    private val tmdbDate = "2026-12-13"

    private val mazeEpisode = TvMazeEpisodeDto(
        season = 2,
        number = 7,
        airdate = airdate,
        airstamp = stamp,
    )

    @Test
    fun `a corroborating TVmaze instant replaces the date-only TMDB date`() {
        val choice = reconcileAirDate(tmdbDate, mazeEpisode, zone)

        // Rows and seals get the corrected calendar day; the scheduler gets the instant.
        assertEquals(airdate, choice.displayDate)
        assertEquals(stamp, choice.schedulingDate)
        assertEquals(
            Instant.parse(stamp).toEpochMilli(),
            AirTimeFormatter.parseAirdate(choice.schedulingDate, zone),
        )
    }

    @Test
    fun `an instant a week away is a numbering shift, never lent`() {
        val previousWeek = TvMazeEpisodeDto(2, 7, "2026-12-04", "2026-12-04T12:00:00+00:00")
        val nextWeek = TvMazeEpisodeDto(2, 7, "2026-12-18", "2026-12-18T12:00:00+00:00")

        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, previousWeek, zone).displayDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, previousWeek, zone).schedulingDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, nextWeek, zone).displayDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, nextWeek, zone).schedulingDate)
    }

    @Test
    fun `without a TMDB date there is nothing to corroborate against`() {
        val choice = reconcileAirDate(null, mazeEpisode, zone)
        assertNull(choice.displayDate)
        assertNull(choice.schedulingDate)
        assertEquals(null, reconcileAirDate(null, null, zone).displayDate)
    }

    @Test
    fun `without a usable stamp the TMDB date stands`() {
        val noStamp = TvMazeEpisodeDto(2, 7, airdate, airstamp = null)
        val badStamp = TvMazeEpisodeDto(2, 7, airdate, airstamp = "junk")

        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, noStamp, zone).displayDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, noStamp, zone).schedulingDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, badStamp, zone).schedulingDate)
        assertEquals(tmdbDate, reconcileAirDate(tmdbDate, null, zone).displayDate)
    }

    @Test
    fun `only numbered regular-season episodes lend a key`() {
        assertEquals(2 to 7, mazeEpisode.airKey())
        assertNull(TvMazeEpisodeDto(season = 0, number = 1, airdate, stamp).airKey())
        assertNull(TvMazeEpisodeDto(season = 2, number = null, airdate, stamp).airKey())
        assertNull(TvMazeEpisodeDto(season = null, number = 9, airdate, stamp).airKey())
    }
}
