package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * عد7: what one discovery scan costs, counted in requests rather than milliseconds.
 *
 * A scan runs on a timer behind `DiscoveryWorker`, so its cost is paid whether or not the user is
 * in the app. The count is deterministic: one show read per followed show, one season read per
 * season (a show's newest [SEASON_LIMIT] only), one watchlist read for the movie half — no matter
 * how many titles are followed.
 *
 * This is the measurement ج9 asks for before a ceiling is set; the numbers live in the plan's §6.
 */
class NotificationScanCostTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-01-10T12:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)

    private val showReads = mutableListOf<Long>()
    private val seasonReads = mutableListOf<Pair<Long, Int>>()
    private var watchlistReads = 0

    @Test
    fun `a fifty show scan costs one read per show, not one per episode`() = runBlocking {
        val detector = detector()

        detector.detect(follows = (1L..50L).map { follow(it) }, cursors = emptyMap())

        assertEquals("one show read per followed show", 50, showReads.size)
        // Two seasons each, newest first and within the season limit: still one read per season.
        assertEquals("one season read per season", 100, seasonReads.size)
        assertEquals("the movie half is read once per scan", 1, watchlistReads)
        assertTrue(
            "a scan must never issue a request per episode: ${seasonReads.size} season reads " +
                "for ${50 * 2 * EPISODES_PER_SEASON} episodes",
            seasonReads.size < 50 * 2 * EPISODES_PER_SEASON,
        )
    }

    @Test
    fun `a scan with nothing followed costs one request, for the movie watchlist`() = runBlocking {
        detector().detect(follows = emptyList(), cursors = emptyMap())

        assertEquals(0, showReads.size)
        assertEquals(0, seasonReads.size)
        assertEquals(1, watchlistReads)
    }

    private fun detector(): ReleaseDetector {
        val shows = object : ShowSnapshotSource {
            override suspend fun show(mediaId: Long): ShowSnapshot {
                showReads += mediaId
                return ShowSnapshot(
                    title = "Show $mediaId",
                    posterPath = null,
                    seasonCount = 2,
                    seasons = listOf(
                        SeasonSnapshot(1, "2025-01-01", EPISODES_PER_SEASON),
                        SeasonSnapshot(2, "2025-06-01", EPISODES_PER_SEASON),
                    ),
                    lastAired = null,
                    next = null,
                )
            }

            override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> {
                seasonReads += mediaId to season
                return (1..EPISODES_PER_SEASON).map { number ->
                    EpisodeSnapshot(number.toLong(), "S${season}E$number", season, number, "2025-01-0$number")
                }
            }
        }
        val watched = object : WatchedEpisodeSource {
            override suspend fun codes(showId: Long): Set<String> = emptySet()
        }
        val movies = object : MovieReleaseSource {
            override suspend fun watchlist(): List<MovieRelease> {
                watchlistReads++
                return emptyList()
            }
        }
        return ReleaseDetector(shows, watched, movies, clock)
    }

    @Test
    fun `a huge season count costs only the newest seasons per cycle`() = runBlocking {
        // ANIME_SUPPORT Card 8: a 23-season show (One Piece scale) must not cost 23 season
        // reads a scan. Only the newest two are fetched; older seasons cannot carry a new
        // episode, and the ordinary-show regression below pins that detection still works.
        val detector = detectorWithSeasons((1..23).toList())

        detector.detect(follows = listOf(follow(37854)), cursors = emptyMap())

        assertEquals("only the newest two seasons are read", listOf(23, 22), seasonReads.map { it.second })
    }

    @Test
    fun `specials never consume a season slot in a scan`() = runBlocking {
        // Season 0 (specials) is a presentation entry since Card 6, not a broadcast season:
        // on a two-regular-season show it must not displace a regular season from the newest
        // two, and on any show it is never fetched for airing detection.
        val detector = detectorWithSeasons(listOf(0, 1, 2, 3))

        detector.detect(follows = listOf(follow(42)), cursors = emptyMap())

        assertEquals("only regular newest seasons are read", listOf(3, 2), seasonReads.map { it.second })
    }

    private fun detectorWithSeasons(seasonNumbers: List<Int>): ReleaseDetector {
        val shows = object : ShowSnapshotSource {
            override suspend fun show(mediaId: Long): ShowSnapshot = ShowSnapshot(
                title = "Long Show",
                posterPath = null,
                seasonCount = seasonNumbers.size,
                seasons = seasonNumbers.map { SeasonSnapshot(it, "2025-01-01", EPISODES_PER_SEASON) },
                lastAired = null,
                next = null,
            )

            override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> {
                seasonReads += mediaId to season
                return (1..EPISODES_PER_SEASON).map { number ->
                    EpisodeSnapshot(number.toLong(), "S${season}E$number", season, number, "2025-01-01")
                }
            }
        }
        val watched = object : WatchedEpisodeSource {
            override suspend fun codes(showId: Long): Set<String> = emptySet()
        }
        val movies = object : MovieReleaseSource {
            override suspend fun watchlist(): List<MovieRelease> {
                watchlistReads++
                return emptyList()
            }
        }
        return ReleaseDetector(shows, watched, movies, clock)
    }

    private fun follow(id: Long) = FollowedTitle(
        mediaId = id,
        mediaType = "tv",
        title = "Show $id",
        posterPath = null,
        createdAt = 0,
    )

    private companion object {
        const val EPISODES_PER_SEASON = 10
    }
}
