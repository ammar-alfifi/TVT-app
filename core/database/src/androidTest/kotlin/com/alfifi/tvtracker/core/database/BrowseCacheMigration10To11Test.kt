package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_10_11
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that drops `browse_items`' TMDB community columns for `imdbVotes`.
 *
 * The table is a disposable cache the mediator refills on the next load, so the migration
 * rebuilds it empty rather than carrying rows across a column set every reader changed.
 * This test prevents a future edit from resurrecting the TMDB columns or breaking the
 * rebuild against the recovered v11 schema export (generated from the historical v11 tree,
 * since that era's build never exported schema JSON).
 */
@RunWith(AndroidJUnit4::class)
class BrowseCacheMigration10To11Test {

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
    fun v10BrowseCacheRebuildsToTheV11Shape() {
        helper.createDatabase(TEST_DB, 10).use { db ->
            db.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                    "`title`, `voteAverage`, `imdbRating`, `ratingSource`, `isAdult`, `fetchedAt`) " +
                    "VALUES ('trending', 0, 603, 'movie', 'The Matrix', 8.7, 8.2, 'imdb', 0, 100)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 11, true, MIGRATION_10_11).use { db ->
            val columns = mutableListOf<String>()
            db.query("PRAGMA table_info(`browse_items`)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) columns += cursor.getString(nameIndex)
            }
            assertTrue("imdbVotes" in columns)
            assertTrue("voteAverage" !in columns)
            db.query("SELECT COUNT(*) FROM `browse_items`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                // Disposable cache: an empty rebuild is the documented behavior.
                assertTrue(cursor.getInt(0) == 0)
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-browse-cache-10-11.db"
    }
}
