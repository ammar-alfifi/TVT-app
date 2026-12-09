package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_33_34
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 33 → 34 adds the air date to the spine.
 *
 * Existing numbers survive with a NULL date (unknown = aired, so no season becomes incomplete on
 * upgrade day), and the seal is untouched. `runMigrationsAndValidate` proves the result equals the
 * exported `34.json`.
 */
@RunWith(AndroidJUnit4::class)
class NumberingMigration33To34Test {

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
    fun existingNumbersSurviveWithNoDateAndTheSealIsUntouched() {
        helper.createDatabase(TEST_DB, 33).use { db ->
            db.execSQL(
                "INSERT INTO `episode_numbers` (`showId`, `mediaType`, `season`, `episode`) " +
                    "VALUES (1396, 'tv', 1, 1), (1396, 'tv', 1, 2)",
            )
            db.execSQL(
                "INSERT INTO `season_numbering` (`showId`, `mediaType`, `season`, `showImdbId`, " +
                    "`source`, `count`, `state`, `digest`, `alignment`, `sealedAt`, `recheckAt`) " +
                    "VALUES (1396, 'tv', 1, 'tt0903747', 'db', 2, 'sealed', 'abc', 1, 10, 20)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 34, true, MIGRATION_33_34).use { db ->
            assertTrue(hasColumn(db, "episode_numbers", "airDate"))
            assertEquals(2, count(db, "episode_numbers"))
            assertEquals(
                0,
                db.query("SELECT COUNT(*) FROM episode_numbers WHERE airDate IS NOT NULL").use { c ->
                    c.moveToFirst()
                    c.getInt(0)
                },
            )
            assertEquals(1, count(db, "season_numbering"))
        }
    }

    @Test
    fun aWrittenAirDateIsAccepted() {
        helper.createDatabase(TEST_DB, 33).use { db ->
            db.execSQL(
                "INSERT INTO `episode_numbers` (`showId`, `mediaType`, `season`, `episode`) " +
                    "VALUES (1396, 'tv', 1, 1)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 34, true, MIGRATION_33_34).use { db ->
            db.execSQL(
                "INSERT INTO `episode_numbers` (`showId`, `mediaType`, `season`, `episode`, `airDate`) " +
                    "VALUES (1396, 'tv', 1, 2, '2026-01-05')",
            )
            db.query("SELECT airDate FROM episode_numbers WHERE episode = 2").use { c ->
                c.moveToFirst()
                assertEquals("2026-01-05", c.getString(0))
            }
            assertEquals(2, count(db, "episode_numbers"))
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            var found = false
            while (c.moveToNext()) {
                if (c.getString(c.getColumnIndexOrThrow("name")) == column) found = true
            }
            found
        }

    private companion object {
        const val TEST_DB = "numbering-migration-33-34.db"
    }
}
