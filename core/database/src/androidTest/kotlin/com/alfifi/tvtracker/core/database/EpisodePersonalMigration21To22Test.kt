package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_21_22
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that gives an episode its own `isLiked`/`review`.
 *
 * Version 22 rebuilds `episodes` so the new `NOT NULL` column carries no SQL default and Room
 * validates byte for byte. This test prevents the rebuild from dropping any pre-existing
 * episode value (or conflating two episodes of one show) while the rows gain `isLiked = 0`
 * and `review = NULL`.
 */
@RunWith(AndroidJUnit4::class)
class EpisodePersonalMigration21To22Test {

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
    fun v21EpisodesKeepEveryValueAndStartUnlikedWithoutReview() {
        helper.createDatabase(TEST_DB, 21).use { db ->
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                    "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `seasonTotal`) " +
                    "VALUES (21, 9, 'tv', 2, 4, 'Episode 4', 1, 100, 8.0, 10), " +
                    "(22, 9, 'tv', 2, 5, 'Episode 5', 0, NULL, NULL, 10)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 22, true, MIGRATION_21_22).use { db ->
            db.query(
                "SELECT `title`, `isWatched`, `watchedAt`, `userRating`, `seasonTotal`, " +
                    "`isLiked`, `review` FROM `episodes` WHERE `episodeId` = 21",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Episode 4", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
                assertEquals(100L, cursor.getLong(2))
                assertEquals(8.0, cursor.getDouble(3), 0.0)
                assertEquals(10, cursor.getInt(4))
                assertEquals(0, cursor.getInt(5))
                assertNull(cursor.getString(6))
            }
            db.query("SELECT COUNT(*) FROM `episodes` WHERE `showId` = 9").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-episode-personal-21-22.db"
    }
}
