package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_31_32
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 31 → 32 adds five indices and touches nothing else.
 *
 * The query-plan guard (`HotQueryIndexTest`) found `SCAN user_media` under the profile counters and
 * `SCAN episodes` under the artwork-repair pass, so the migration is a set of `CREATE INDEX`
 * statements: every row must come through byte-for-byte, and the schema must then match the
 * exported `32.json` — [MigrationTestHelper.runMigrationsAndValidate] proves the second half.
 */
@RunWith(AndroidJUnit4::class)
class IndexMigration31To32Test {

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
    fun indicesAreAddedAndEveryRowSurvives() {
        helper.createDatabase(TEST_DB, 31).use { db ->
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `isAdult`, `createdAt`, `updatedAt`) VALUES " +
                    "(1399, 'tv', 'صراع العروش', NULL, NULL, 9.5, NULL, 1, 0, 1, 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                    "`title`, `isWatched`, `userRating`, `isLiked`) VALUES " +
                    "(1, 1399, 'tv', 1, 1, 'الشتاء قادم', 1, 8.0, 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 32, true, MIGRATION_31_32).use { db ->
            assertEquals(1, count(db, "user_media"))
            assertEquals(1, count(db, "episodes"))
            assertEquals(9.5, ratingOf(db), 0.0)

            listOf("isWatched", "isLiked", "userRating").forEach { column ->
                assertTrue(
                    "user_media index on $column is missing",
                    hasIndex(db, "user_media", "index_user_media_$column"),
                )
                assertTrue(
                    "episodes index on $column is missing",
                    hasIndex(db, "episodes", "index_episodes_$column"),
                )
            }

            // An index that exists but cannot answer the access it was added for is not an index.
            assertTrue(
                "the profile's counter still walks the table",
                planOf(db, "SELECT COUNT(*) FROM `user_media` WHERE `isWatched` = 1 " +
                    "AND `mediaType` = 'movie'").none { it.startsWith("SCAN user_media") },
            )
            assertTrue(
                "the artwork repair still walks the episodes",
                planOf(db, "SELECT * FROM `episodes` WHERE `isWatched` = 1 LIMIT 200")
                    .none { it.startsWith("SCAN episodes") },
            )
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun ratingOf(db: SupportSQLiteDatabase): Double =
        db.query("SELECT `userRating` FROM `user_media` WHERE `mediaId` = 1399").use { cursor ->
            cursor.moveToFirst()
            cursor.getDouble(0)
        }

    private fun hasIndex(db: SupportSQLiteDatabase, table: String, index: String): Boolean =
        db.query("SELECT `name` FROM `sqlite_master` WHERE `type` = 'index' AND `tbl_name` = ?", arrayOf(table))
            .use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            .contains(index)

    private fun planOf(db: SupportSQLiteDatabase, sql: String): List<String> =
        db.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            val detail = cursor.getColumnIndexOrThrow("detail")
            buildList { while (cursor.moveToNext()) add(cursor.getString(detail)) }
        }

    private companion object {
        const val TEST_DB = "index-migration-31-32.db"
    }
}
