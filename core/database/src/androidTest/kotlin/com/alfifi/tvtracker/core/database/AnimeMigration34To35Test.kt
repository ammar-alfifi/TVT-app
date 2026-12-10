package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_34_35
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 34 → 35 stores the raw anime-classification inputs on the filtered/aggregated rows:
 * `browse_items` and `user_media` each gain `originCountries` + `originalLanguage`.
 *
 * Existing rows survive untouched with NULL origin (unknown classifies as not-anime until the
 * ordinary enrichment refills it on open — no mass rewrite at migration time), and
 * `runMigrationsAndValidate` proves the result equals the exported `35.json`.
 */
@RunWith(AndroidJUnit4::class)
class AnimeMigration34To35Test {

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
    fun existingRowsSurviveWithUnknownOriginUntilEnrichment() {
        helper.createDatabase(TEST_DB, 34).use { db ->
            db.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                    "`title`, `posterPath`, `backdropPath`, `overview`, `releaseDate`, `isAdult`, " +
                    "`genreIds`, `fetchedAt`) " +
                    "VALUES ('browse|tv|discover', 0, 37854, 'tv', 'ون بيس', NULL, NULL, NULL, " +
                    "'1999-10-20', 0, '16,10759', 1)",
            )
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `isAdult`, `genres`, `createdAt`, `updatedAt`) " +
                    "VALUES (37854, 'tv', 'ون بيس', NULL, NULL, 9.5, NULL, 1, 0, 1, 0, '16,10759', 1, 2)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 35, true, MIGRATION_34_35).use { db ->
            assertTrue(hasColumn(db, "browse_items", "originCountries"))
            assertTrue(hasColumn(db, "browse_items", "originalLanguage"))
            assertTrue(hasColumn(db, "user_media", "originCountries"))
            assertTrue(hasColumn(db, "user_media", "originalLanguage"))
            assertEquals(1, count(db, "browse_items"))
            assertEquals(1, count(db, "user_media"))
            assertEquals(
                0,
                db.query(
                    "SELECT COUNT(*) FROM user_media WHERE originCountries IS NOT NULL " +
                        "OR originalLanguage IS NOT NULL",
                ).use { c ->
                    c.moveToFirst()
                    c.getInt(0)
                },
            )
            assertEquals(
                0,
                db.query(
                    "SELECT COUNT(*) FROM browse_items WHERE originCountries IS NOT NULL " +
                        "OR originalLanguage IS NOT NULL",
                ).use { c ->
                    c.moveToFirst()
                    c.getInt(0)
                },
            )
        }
    }

    @Test
    fun aWrittenOriginRoundTripsAndUnknownOriginNeverMatchesTheAnimeLocalFilter() {
        helper.createDatabase(TEST_DB, 34).use { db ->
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `isAdult`, `createdAt`, `updatedAt`) " +
                    "VALUES (1, 'tv', 'أ', NULL, NULL, NULL, NULL, 0, 0, 0, 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `isAdult`, `createdAt`, `updatedAt`) " +
                    "VALUES (2, 'tv', 'ب', NULL, NULL, NULL, NULL, 0, 0, 0, 0, 1, 1)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 35, true, MIGRATION_34_35).use { db ->
            db.execSQL(
                "UPDATE `user_media` SET `originCountries` = 'JP', `originalLanguage` = 'ja' " +
                    "WHERE mediaId = 1",
            )
            db.query("SELECT originCountries, originalLanguage FROM user_media").use { c ->
                c.moveToFirst()
                assertEquals("JP", c.getString(0))
                assertEquals("ja", c.getString(1))
            }
            // The local "anime only" predicate over stored columns never returns unknown rows:
            // after enrichment writes JP/ja row 1 matches; row 2 (never enriched, NULL origin)
            // does not — exactly one of the two rows passes.
            assertEquals(
                1,
                db.query(
                    "SELECT COUNT(*) FROM user_media WHERE originCountries IS NOT NULL",
                ).use { c ->
                    c.moveToFirst()
                    c.getInt(0)
                },
            )
            db.query("SELECT COUNT(*) FROM user_media WHERE mediaId = 2 AND originCountries IS NULL")
                .use { c ->
                    c.moveToFirst()
                    assertEquals(1, c.getInt(0))
                }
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
        const val TEST_DB = "anime-migration-34-35.db"
    }
}
