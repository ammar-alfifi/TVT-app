package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_36_37
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 36 → 37 adds the nullable `ratedAt` column to `custom_list_items` only: every list row keeps
 * its values, the existing rating starts with no date, and no trigger or table is rebuilt.
 */
@RunWith(AndroidJUnit4::class)
class SmartListRatedAtMigration36To37Test {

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
    fun migrationKeepsEveryListRowAndStartsRatedAtNull() {
        helper.createDatabase(TEST_DB, 36).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (1, 'قائمتي', 10, 0, 'list', 'auto', 'manual', 'all', 10)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                    "VALUES (1, 'movie:603', 'movie', 0, 'The Matrix', 'poster', 8.5, 30, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 37, true, MIGRATION_36_37).use { db ->
            db.query(
                "SELECT `listId`, `title`, `personalRating`, `addedAt`, `ratedAt` " +
                    "FROM `custom_list_items` WHERE `listId` = 1 AND `itemKey` = 'movie:603'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
                assertEquals("The Matrix", cursor.getString(1))
                assertEquals(8.5, cursor.getDouble(2), 0.0)
                assertEquals(30L, cursor.getLong(3))
                assertNull(cursor.getString(4))
            }
            // The migration refreshes the trigger body too: a Room `INSERT OR REPLACE` bumps the
            // revision instead of resetting it through the old `INSERT OR IGNORE ...; UPDATE` body.
            db.execSQL(
                "INSERT OR REPLACE INTO `browse_items` (`label`, `orderIndex`, `mediaId`, " +
                    "`mediaType`, `title`, `isAdult`, `fetchedAt`) " +
                    "VALUES ('smart|test', 1, 603, 'movie', 'The Matrix', 0, 10)",
            )
            db.query("SELECT `revision` FROM `smart_list_meta` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "smart-list-rated-at-36-37.db"
    }
}
