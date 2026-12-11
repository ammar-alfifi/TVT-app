package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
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
 * The coordinator is the one commit point of a scan: detection candidates land in the store,
 * every advanced cursor is written, and the summary reports how many events were *newly*
 * stored — not how many the detector re-offered. A re-offered upcoming episode is therefore
 * discovered once and then never again.
 */
class NotificationCoordinatorTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-01-10T12:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)

    private val aired = EpisodeSnapshot(1, "S1E1", 1, 1, "2026-01-05")
    private val upcoming = EpisodeSnapshot(2, "S1E2", 1, 2, "2026-01-12")

    // A date-only air date reads at the formatter's default air time, 20:00 in the scan zone.
    private val upcomingAirAt = Instant.parse("2026-01-12T20:00:00Z").toEpochMilli()

    private val follow = FollowedTitle(
        mediaId = 7,
        mediaType = "tv",
        title = "Show",
        posterPath = null,
        createdAt = now,
    )

    private fun detector(showsFail: Boolean = false): ReleaseDetector {
        val shows = object : ShowSnapshotSource {
            override suspend fun show(mediaId: Long): ShowSnapshot {
                if (showsFail) throw IllegalStateException("source down")
                return ShowSnapshot(
                    title = "Show",
                    posterPath = null,
                    seasonCount = 1,
                    seasons = listOf(SeasonSnapshot(1, "2026-01-01", 2)),
                    lastAired = aired,
                    next = upcoming,
                )
            }

            override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> =
                listOf(aired, upcoming)
        }
        val watched = object : WatchedEpisodeSource {
            override suspend fun codes(showId: Long) = emptySet<String>()
        }
        val movies = object : MovieReleaseSource {
            override suspend fun watchlist() = emptyList<MovieRelease>()
        }
        return ReleaseDetector(shows, watched, movies, clock)
    }

    private fun coordinator(showsFail: Boolean = false): Pair<NotificationCoordinator, FakeCursorDao> {
        val cursors = FakeCursorDao()
        val coordinator = NotificationCoordinator(
            release = detector(showsFail),
            store = NotificationStore(FakeNotificationStoreDao(), TransactionRunner { block -> block() }),
            cursors = cursors,
            clock = clock,
            transactions = TransactionRunner { block -> block() },
        )
        return coordinator to cursors
    }

    @Test
    fun `the first scan primes every cursor and discovers nothing`() = runBlocking {
        val (coordinator, cursors) = coordinator()

        val summary = coordinator.scan(listOf(follow))

        assertEquals(0, summary.discovered)
        assertEquals(0, summary.failed)
        val stored = cursors.allCursors()
        assertEquals(listOf("release:7"), stored.map { it.key })
        assertTrue(stored.single().primed)
        assertTrue(stored.single().value.contains("S1E1"))
        assertEquals(now, stored.single().updatedAt)
    }

    @Test
    fun `a primed scan stores the upcoming episode and reports its air time`() = runBlocking {
        val (coordinator, cursors) = coordinator()
        coordinator.scan(listOf(follow))

        val summary = coordinator.scan(listOf(follow))

        assertEquals(1, summary.discovered)
        assertEquals(0, summary.failed)
        assertEquals(upcomingAirAt, summary.nextAirAt)
        assertEquals(1, cursors.allCursors().size)
    }

    @Test
    fun `re-offering the same upcoming episode discovers nothing new`() = runBlocking {
        val (coordinator, _) = coordinator()
        coordinator.scan(listOf(follow))
        coordinator.scan(listOf(follow))

        val third = coordinator.scan(listOf(follow))

        assertEquals(0, third.discovered)
    }

    @Test
    fun `a failing source is reported as one failed scan, not swallowed`() = runBlocking {
        val (coordinator, cursors) = coordinator(showsFail = true)

        val summary = coordinator.scan(listOf(follow))

        assertEquals(0, summary.discovered)
        assertEquals(1, summary.failed)
        assertTrue(cursors.allCursors().isEmpty())
    }

    private class FakeCursorDao : NotificationCursorDao {
        private val rows = linkedMapOf<String, NotificationCursorEntity>()

        override suspend fun get(key: String): NotificationCursorEntity? = rows[key]

        override suspend fun allCursors(): List<NotificationCursorEntity> = rows.values.toList()

        override suspend fun put(entity: NotificationCursorEntity) {
            rows[entity.key] = entity
        }

        override suspend fun delete(key: String) {
            rows.remove(key)
        }
    }
}
