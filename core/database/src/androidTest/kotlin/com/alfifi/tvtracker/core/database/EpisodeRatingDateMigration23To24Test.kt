package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_23_24
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that gives an episode's score its own date.
 *
 * Version 24 adds `ratedAt` to `episodes`; every existing value survives and the new column starts
 * empty. The list then falls back to the watched date, so an episode scored before the upgrade is
 * still dated instead of dropping below the ones that follow.
 */
@RunWith(AndroidJUnit4::class)
class EpisodeRatingDateMigration23To24Test {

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
    fun v23EpisodesKeepEveryValueAndStartWithoutARatingDate() {
        helper.createDatabase(TEST_DB, 23).use { db ->
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                    "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`, " +
                    "`review`, `seasonTotal`, `stillPath`) " +
                    "VALUES (21, 9, 'tv', 2, 4, 'Episode 4', 1, $WATCHED_AT, 8.0, 1, " +
                    "'A note', 10, '/still-2x4.jpg')",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 24, true, MIGRATION_23_24).use { db ->
            assertEpisode(db)
            db.execSQL("UPDATE `episodes` SET `ratedAt` = $RATED_AT WHERE `episodeId` = 21")
            db.query("SELECT `ratedAt` FROM `episodes` WHERE `episodeId` = 21").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(RATED_AT, cursor.getLong(0))
            }
        }
    }

    private fun assertEpisode(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT `showId`, `season`, `episode`, `title`, `isWatched`, `watchedAt`, " +
                "`userRating`, `isLiked`, `review`, `seasonTotal`, `stillPath`, `ratedAt` " +
                "FROM `episodes` WHERE `episodeId` = 21",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(9L, cursor.getLong(0))
            assertEquals(2, cursor.getInt(1))
            assertEquals(4, cursor.getInt(2))
            assertEquals("Episode 4", cursor.getString(3))
            assertEquals(1, cursor.getInt(4))
            assertEquals(WATCHED_AT, cursor.getLong(5))
            assertEquals(8.0, cursor.getDouble(6), 0.0)
            assertEquals(1, cursor.getInt(7))
            assertEquals("A note", cursor.getString(8))
            assertEquals(10, cursor.getInt(9))
            assertEquals("/still-2x4.jpg", cursor.getString(10))
            assertNull(cursor.getString(11))
        }
    }

    private companion object {
        const val TEST_DB = "episode-rating-date-migration-23-24.db"
        const val WATCHED_AT = 1_700_000_000_000L
        const val RATED_AT = 1_700_000_100_000L
    }
}
