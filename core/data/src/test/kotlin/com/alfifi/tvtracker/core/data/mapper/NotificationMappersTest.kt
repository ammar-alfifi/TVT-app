package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.WatchedFollowRow
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The detector's input shapes: a watched row becomes a follow field-for-field, and a TMDB
 * show payload becomes the show snapshot
 * the scan reads — including a null show name reading as an empty title the detector can
 * fall back from, never as a crash.
 */
class NotificationMappersTest {

    @Test
    fun `a watched follow row maps field for field`() {
        val row = WatchedFollowRow(
            mediaId = 7,
            mediaType = "tv",
            title = "Show",
            posterPath = "/p.jpg",
            createdAt = 123L,
        )

        val domain = row.toDomain()

        assertEquals(7L, domain.mediaId)
        assertEquals("tv", domain.mediaType)
        assertEquals("Show", domain.title)
        assertEquals("/p.jpg", domain.posterPath)
        assertEquals(123L, domain.createdAt)
    }

    @Test
    fun `an episode-to-air dto maps onto the episode snapshot`() {
        val dto = TmdbEpisodeToAirDto(
            id = 5,
            name = "Pilot",
            seasonNumber = 1,
            episodeNumber = 1,
            airDate = "2026-01-05",
        )

        val snapshot = dto.toSnapshot()

        assertEquals(5L, snapshot.id)
        assertEquals("Pilot", snapshot.title)
        assertEquals(1, snapshot.season)
        assertEquals(1, snapshot.number)
        assertEquals("2026-01-05", snapshot.airDate)
    }

    @Test
    fun `a show response maps title poster seasons and to-air episodes`() {
        val response = TmdbShowResponse(
            id = 7,
            name = "Show",
            posterPath = "/s.jpg",
            numberOfSeasons = 2,
            seasons = listOf(
                TmdbSeasonSummaryDto(id = 1, seasonNumber = 1, airDate = "2026-01-01", episodeCount = 8),
            ),
            lastEpisodeToAir = TmdbEpisodeToAirDto(seasonNumber = 1, episodeNumber = 8),
            nextEpisodeToAir = TmdbEpisodeToAirDto(seasonNumber = 2, episodeNumber = 1),
        )

        val snapshot = response.toSnapshot()

        assertEquals("Show", snapshot.title)
        assertEquals("/s.jpg", snapshot.posterPath)
        assertEquals(2, snapshot.seasonCount)
        assertEquals(1, snapshot.seasons.single().number)
        assertEquals(8, snapshot.seasons.single().episodeCount)
        assertEquals(8, snapshot.lastAired?.number)
        assertEquals(2, snapshot.next?.season)
        assertEquals(1, snapshot.next?.number)
    }

    @Test
    fun `a show with no name maps to an empty title, not a crash`() {
        val snapshot = TmdbShowResponse(id = 7, name = null).toSnapshot()

        assertEquals("", snapshot.title)
        assertEquals(null, snapshot.posterPath)
        assertEquals(null, snapshot.lastAired)
        assertEquals(null, snapshot.next)
    }
}
