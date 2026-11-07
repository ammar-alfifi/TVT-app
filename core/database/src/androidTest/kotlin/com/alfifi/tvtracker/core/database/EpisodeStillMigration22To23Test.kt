package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_22_23
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that gives an episode its own still.
 *
 * Version 23 adds `stillPath` to `episodes`; every existing value survives and the new column
 * starts empty, which the profile reads as "fall back to the show's backdrop".
 */
@RunWith(AndroidJUnit4::class)
class EpisodeStillMigration22To23Test {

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
    fun v22EpisodesKeepTheirValuesAndStartWithoutAStill() {
        helper.createDatabase(TEST_DB, 22).use { db ->
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                    "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`, " +
                    "`review`, `seasonTotal`) " +
                    "VALUES (21, 9, 'tv', 2, 4, 'Episode 4', 1, $WATCHED_AT, 8.0, 1, " +
                    "'A note', 10)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 23, true, MIGRATION_22_23).use { db ->
            assertEpisode(db)
        }
    }

    @Test
    fun v23StoresAnEpisodeStill() {
        helper.createDatabase(TEST_DB, 22).use { db ->
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                    "`episode`, `isWatched`, `watchedAt`, `isLiked`) " +
                    "VALUES (22, 9, 'tv', 2, 5, 0, NULL, 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 23, true, MIGRATION_22_23).use { db ->
            db.execSQL("UPDATE `episodes` SET `stillPath` = '/still-2x5.jpg' WHERE `episodeId` = 22")
            db.query("SELECT `stillPath` FROM `episodes` WHERE `episodeId` = 22").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("/still-2x5.jpg", cursor.getString(0))
            }
        }
    }

    private fun assertEpisode(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT `showId`, `season`, `episode`, `title`, `isWatched`, `watchedAt`, " +
                "`userRating`, `isLiked`, `review`, `seasonTotal`, `stillPath` " +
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
            assertNull(cursor.getString(10))
        }
    }

    private companion object {
        const val TEST_DB = "episode-still-migration-22-23.db"
        const val WATCHED_AT = 1_700_000_000_000L
    }
}
