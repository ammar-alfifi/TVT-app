package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_27_28
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 27 → 28 adds two indices and touches nothing else.
 *
 * The measurement probe asked for them structurally (`SCAN browse_items` for the catalogue's
 * `GROUP BY (mediaType, mediaId)`, and a keyless per-row `SEARCH i2` on `custom_list_items`), so the
 * migration is an `CREATE INDEX` pair: every row must come through byte-for-byte, and the schema
 * must then match the exported `28.json` — [MigrationTestHelper.runMigrationsAndValidate] is what
 * proves the second half.
 */
@RunWith(AndroidJUnit4::class)
class IndexMigration27To28Test {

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
        helper.createDatabase(TEST_DB, 27).use { db ->
            db.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, `title`, " +
                    "`isAdult`, `fetchedAt`) VALUES ('browse|seed', 3, 941, 'movie', 'Work', 0, 11)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                    "VALUES (1, 'movie:941', 'movie', 0, 'Work', 'POSTER', 8.5, 7, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 28, true, MIGRATION_27_28).use { db ->
            assertEquals(1, count(db, "browse_items"))
            assertEquals(1, count(db, "custom_list_items"))
            assertEquals(8.5, ratedValue(db), 0.0)

            assertTrue("browse_items index is missing", hasIndex(db, "browse_items", BROWSE_INDEX))
            assertTrue(
                "custom_list_items index is missing",
                hasIndex(db, "custom_list_items", ITEM_KEY_INDEX),
            )
            // An index that exists but cannot answer the access it was added for is not an index.
            assertTrue(planOf(db, "SELECT * FROM `browse_items` WHERE `mediaType` = 'movie' " +
                "AND `mediaId` = 941").any { it.contains(BROWSE_INDEX) })
            assertTrue(planOf(db, "SELECT `personalRating` FROM `custom_list_items` " +
                "WHERE `itemKey` = 'movie:941'").any { it.contains(ITEM_KEY_INDEX) })

            // The genre column belongs to this same migration (D8): an old row has no genres, so a
            // genre rule honestly cannot match it until the row is fetched again.
            db.query("SELECT `genreIds` FROM `browse_items`").use { cursor ->
                cursor.moveToFirst()
                assertTrue(cursor.isNull(0))
            }
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun ratedValue(db: SupportSQLiteDatabase): Double =
        db.query("SELECT `personalRating` FROM `custom_list_items`").use { cursor ->
            cursor.moveToFirst()
            cursor.getDouble(0)
        }

    private fun hasIndex(db: SupportSQLiteDatabase, table: String, index: String): Boolean =
        db.query("PRAGMA index_list(`$table`)").use { cursor ->
            val name = cursor.getColumnIndex("name")
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(name) == index) found = true
            found
        }

    private fun planOf(db: SupportSQLiteDatabase, sql: String): List<String> =
        db.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            val detail = cursor.getColumnIndex("detail")
            buildList { while (cursor.moveToNext()) add(cursor.getString(detail)) }
        }

    private companion object {
        const val TEST_DB = "migration-indices-27-28.db"
        const val BROWSE_INDEX = "index_browse_items_mediaType_mediaId"
        const val ITEM_KEY_INDEX = "index_custom_list_items_itemKey"
    }
}
