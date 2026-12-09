package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The completion query reads the sealed spine only, and never hides a row from the watched
 * counters.
 *
 * On a real SQLite: a sealed season lists its spine rows with the user's mark and air date; an
 * orphan (a watched episode outside the spine) is absent here but still counted by
 * `observeWatchedCount`, and an unsealed season contributes nothing at all.
 */
@RunWith(AndroidJUnit4::class)
class SpineCompletionQueryTest {

    private lateinit var db: TvDatabase
    private lateinit var context: Context

    @Before
    fun open() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() = db.close()

    @Test
    fun a_sealed_season_lists_its_spine_and_an_orphan_stays_out_but_counted() = runBlocking {
        seal(showId = 1, season = 1, digest = "d1")
        number(showId = 1, season = 1, episode = 1, airDate = "2999-01-01")
        number(showId = 1, season = 1, episode = 2, airDate = null)
        // Unsealed season: its numbers are not an answer yet.
        number(showId = 1, season = 2, episode = 1, airDate = null)
        episode(showId = 1, season = 1, episode = 1, watched = true)
        episode(showId = 1, season = 1, episode = 2, watched = false)
        // An orphan: the user watched an episode the spine does not contain.
        episode(showId = 1, season = 1, episode = 99, watched = true)

        val rows = db.episodeDao().observeSealedSpine("tv").first()

        assertEquals(listOf(1 to 1, 1 to 2), rows.map { it.season to it.episode })
        assertEquals("2999-01-01", rows.first().airDate)
        assertEquals(listOf(true, false), rows.map { it.isWatched })
        // The orphan is not part of completion…
        assertEquals(0, rows.count { it.episode == 99 })
        // …but the watched counter still sees every watched row, orphan included.
        assertEquals(2, db.episodeDao().observeWatchedCount("tv").first())
    }

    private fun seal(showId: Long, season: Int, digest: String) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `season_numbering` (`showId`, `mediaType`, `season`, `showImdbId`, " +
                "`source`, `count`, `state`, `digest`, `alignment`, `sealedAt`, `recheckAt`) " +
                "VALUES ($showId, 'tv', $season, 'tt0903747', 'db', 2, 'sealed', '$digest', 1, 10, 20)",
        )
    }

    private fun number(showId: Long, season: Int, episode: Int, airDate: String?) {
        val date = airDate?.let { "'$it'" } ?: "NULL"
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episode_numbers` (`showId`, `mediaType`, `season`, `episode`, `airDate`) " +
                "VALUES ($showId, 'tv', $season, $episode, $date)",
        )
    }

    private fun episode(showId: Long, season: Int, episode: Int, watched: Boolean) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `isLiked`) " +
                "VALUES (NULL, $showId, 'tv', $season, $episode, NULL, ${if (watched) 1 else 0}, 0)",
        )
    }
}
