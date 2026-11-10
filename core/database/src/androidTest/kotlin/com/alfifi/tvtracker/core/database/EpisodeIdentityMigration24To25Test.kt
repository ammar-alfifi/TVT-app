package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_24_25
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that makes an episode's identity its season/episode pair.
 *
 * Version 25 keys `episodes` by (show, mediaType, season, episode) instead of TMDB's `episodeId`,
 * which every read had ignored anyway. The rows the user built must survive untouched; the one
 * thing the migration decides is which row wins when the old key allowed a duplicate — the one
 * carrying the most personal state.
 */
@RunWith(AndroidJUnit4::class)
class EpisodeIdentityMigration24To25Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TvDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun removeOldDatabase() {
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun v24RowsKeepEveryValueAcrossTheKeyChange() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            db.execSQL(insert(watchedAt = WATCHED_AT, rating = 8.0, ratedAt = RATED_AT))
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(1, count(db))
            db.query(
                "SELECT `episodeId`, `title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, " +
                    "`seasonTotal`, `stillPath` FROM `episodes` WHERE `showId` = 9 " +
                    "AND `season` = 2 AND `episode` = 4",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(21L, cursor.getLong(0))
                assertEquals("Episode 4", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(WATCHED_AT, cursor.getLong(3))
                assertEquals(8.0, cursor.getDouble(4), 0.0)
                assertEquals(RATED_AT, cursor.getLong(5))
                assertEquals(10, cursor.getInt(6))
                assertEquals("/still-2x4.jpg", cursor.getString(7))
            }
        }
    }

    @Test
    fun duplicateSeasonEpisodeRowsCollapseOntoTheWatchedOne() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            // Two TMDB ids for the same episode: the row the old key allowed, the new one forbids.
            db.execSQL(insert(episodeId = 21, watched = 0, watchedAt = 0, rating = null, ratedAt = null))
            db.execSQL(insert(episodeId = 22, watched = 1, watchedAt = WATCHED_AT, rating = 8.0, ratedAt = RATED_AT))
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(1, count(db))
            db.query("SELECT `isWatched`, `watchedAt` FROM `episodes`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(WATCHED_AT, cursor.getLong(1))
            }
        }
    }

    @Test
    fun aSecondEpisodeOfTheSameSeasonIsNotFoldedIntoTheFirst() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            db.execSQL(insert(episodeId = 21, episode = 4, watched = 1, watchedAt = WATCHED_AT))
            db.execSQL(insert(episodeId = 22, episode = 5, watched = 0, watchedAt = 0))
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(2, count(db))
        }
    }

    private fun count(db: SupportSQLiteDatabase): Int =
        db.query("SELECT COUNT(*) FROM `episodes`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }

    @Suppress("LongParameterList") // one row, every column — the shape of the table.
    private fun insert(
        episodeId: Long = 21,
        episode: Int = 4,
        watched: Int = 1,
        watchedAt: Long = WATCHED_AT,
        rating: Double? = 8.0,
        ratedAt: Long? = RATED_AT,
    ): String = "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
        "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, " +
        "`review`, `seasonTotal`, `stillPath`) VALUES ($episodeId, 9, 'tv', 2, $episode, " +
        "'Episode $episode', $watched, $watchedAt, ${rating ?: "NULL"}, ${ratedAt ?: "NULL"}, 1, " +
        "'A note', 10, '/still-2x4.jpg')"

    private companion object {
        const val TEST_DB = "episode-identity-migration-24-25.db"
        const val WATCHED_AT = 1_700_000_000_000L
        const val RATED_AT = 1_700_000_100_000L
    }
}
