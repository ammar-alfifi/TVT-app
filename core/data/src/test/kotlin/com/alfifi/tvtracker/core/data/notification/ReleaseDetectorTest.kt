package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * Trakt parity rules: the first successful check primes and announces nothing, a later check
 * announces each release once, an episode already in the watch log is skipped, and an upcoming
 * release becomes a pending event whose delivery time is the air time minus the chosen offset.
 */
class ReleaseDetectorTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-01-10T12:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)

    private val aired = EpisodeSnapshot(1, "S1E1", 1, 1, "2026-01-05")
    private val upcoming = EpisodeSnapshot(2, "S1E2", 1, 2, "2026-01-12")

    private val show = ShowSnapshot(
        title = "Show",
        posterPath = "/p.jpg",
        seasonCount = 1,
        seasons = listOf(SeasonSnapshot(1, "2026-01-01", 2)),
        lastAired = aired,
        next = upcoming,
    )

    private fun detector(
        watched: Set<String> = emptySet(),
        movies: List<MovieRelease> = emptyList(),
    ): ReleaseDetector {
        val shows = object : ShowSnapshotSource {
            override suspend fun show(mediaId: Long) = show
            override suspend fun episodes(mediaId: Long, season: Int) = listOf(aired, upcoming)
        }
        val log = object : WatchedEpisodeSource {
            override suspend fun codes(showId: Long) = watched
        }
        val films = object : MovieReleaseSource {
            override suspend fun watchlist() = movies
        }
        return ReleaseDetector(shows, log, films, clock)
    }

    private val follow = FollowedTitle(
        mediaId = 7,
        mediaType = "tv",
        title = "Show",
        posterPath = null,
        createdAt = now,
    )

    @Test
    fun `the first check primes and announces nothing`() = runBlocking {
        val result = detector().detect(listOf(follow), emptyMap())
        assertTrue(result.candidates.isEmpty())
        assertEquals(1, result.cursors.size)
        assertTrue(result.cursors.single().primed)
    }

    @Test
    fun `a primed check announces the upcoming episode before it airs`() = runBlocking {
        val primed = detector().detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }
        val result = detector().detect(listOf(follow), primed)
        assertEquals(listOf(NotificationKind.EPISODE_RELEASE), result.candidates.map { it.kind })
        val payload = result.candidates.single().payload as EventPayload.Episode
        assertEquals(2, payload.number)
        assertTrue(payload.airAt > now)
        assertEquals("Show", payload.showTitle)
        // The air time is the release moment; the chosen delivery time moves the notification.
        assertEquals(payload.airAt, result.candidates.single().occurredAt)
    }

    @Test
    fun `a precise air instant is the release moment, not the date-only evening pin`() = runBlocking {
        // TVmaze lends an instant (see PreciseAirDateTest); the detector must schedule exactly
        // there instead of re-pinning it to 20:00 local the way a bare TMDB date is handled.
        val stamp = "2026-01-12T09:00:00+00:00"
        val stamped = EpisodeSnapshot(2, "S1E2", 1, 2, stamp)
        val shows = object : ShowSnapshotSource {
            override suspend fun show(mediaId: Long) = show
            override suspend fun episodes(mediaId: Long, season: Int) = listOf(aired, stamped)
        }
        val log = object : WatchedEpisodeSource {
            override suspend fun codes(showId: Long): Set<String> = emptySet()
        }
        val films = object : MovieReleaseSource {
            override suspend fun watchlist(): List<MovieRelease> = emptyList()
        }
        val precise = ReleaseDetector(shows, log, films, clock)

        val primed = precise.detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }
        val result = precise.detect(listOf(follow), primed)

        assertEquals(Instant.parse(stamp).toEpochMilli(), result.candidates.single().occurredAt)
    }

    @Test
    fun `re-running a cycle re-offers the pending episode under one key`() = runBlocking {
        // ANIME_SUPPORT Card 8 regression: capping the scan to the newest seasons must not
        // affect ordinary-show detection, and the delivery-dedup identity (the event key)
        // stays stable across cycles so the same episode is announced once.
        val primed = detector().detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }
        val first = detector().detect(listOf(follow), primed)
        val second = detector().detect(listOf(follow), first.cursors.associateBy { it.key })

        assertEquals(1, first.candidates.size)
        assertEquals(
            first.candidates.map { it.key },
            second.candidates.map { it.key },
        )
    }

    @Test
    fun `an episode already in the watch log is never announced`() = runBlocking {
        val primed = detector().detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }
        val result = detector(watched = setOf("S1E1")).detect(listOf(follow), primed)
        val numbers = result.candidates.map { (it.payload as EventPayload.Episode).number }
        assertEquals(listOf(2), numbers)
    }

    @Test
    fun `a movie in the plan to watch list is announced once`() = runBlocking {
        val films = listOf(MovieRelease(11, "Film", "2026-01-14", null))
        val primed = detector(movies = films).detect(listOf(follow), emptyMap())
            .cursors.associateBy { it.key }
        val first = detector(movies = films).detect(listOf(follow), primed)
        val movie = first.candidates.single { it.kind == NotificationKind.MOVIE_RELEASE }
        // A future release keeps its key across scans: the unique EventKey is what stops a second
        // notification, not the cursor (which only remembers what already aired at first check).
        val second = detector(movies = films).detect(listOf(follow), first.cursors.associateBy { it.key })
        assertEquals(movie.key, second.candidates.single { it.kind == NotificationKind.MOVIE_RELEASE }.key)
    }

    @Test
    fun `an unfollowed show yields no candidates and no cursor`() = runBlocking {
        val result = detector().detect(emptyList(), emptyMap())
        assertTrue(result.candidates.isEmpty())
        assertTrue(result.cursors.isEmpty())
    }

    @Test
    fun `a baseline from another numbering is re-primed silently`() = runBlocking {
        // An old cursor: the JSON has no `numbering`, so it decodes as the empty string.
        val old = SourceCursor(key = "release:7", value = """{"known":["S1E1"]}""", updatedAt = 0)

        val result = detector().detect(listOf(follow), mapOf(old.key to old))

        // Nothing is announced on the rebase, and the stored baseline now carries the version.
        assertTrue(result.candidates.isEmpty())
        val rebased = result.cursors.single().value
        assertTrue(rebased.contains("spine-v1"))
        // The next scan reads the new baseline normally: the upcoming episode is announced once.
        val next = detector().detect(
            listOf(follow),
            result.cursors.associateBy { it.key },
        )
        assertEquals(listOf(2), next.candidates.map { (it.payload as EventPayload.Episode).number })
    }

    @Test
    fun `the next air time is reported for scheduling`() = runBlocking {
        val primed = detector().detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }
        val result = detector().detect(listOf(follow), primed)
        assertNotNull(result.nextAirAt)
        assertTrue(requireNotNull(result.nextAirAt) > now)
        assertTrue(primed.isNotEmpty())
        assertTrue(primed.values.all { it is SourceCursor })
    }
}
