package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_17_18
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade to the smart lists: one nullable column, and not one row touched.
 *
 * Every list that exists today must survive as a plain list (`rulesJson` null), with its name,
 * folder, cover and every stored item intact — the rule set only ever adds a way to fill a list, it
 * never rewrites one.
 */
@RunWith(AndroidJUnit4::class)
class ListsMigration17To18Test {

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
    fun v17DatabaseMigratesAndKeepsListsAndItems() {
        helper.createDatabase(TEST_DB, 17).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `description`, `coverUrl`, `createdAt`, " +
                    "`sortOrder`, `fieldsConfig`, `folderId`, `viewMode`, `contentType`, " +
                    "`coverMode`, `coverItemKey`, `sortMode`, `typeFilter`, `sourceId`, " +
                    "`updatedAt`) VALUES (1, 'أفلامي', 'وصف', NULL, 10, 0, NULL, NULL, 'cards', " +
                    "NULL, 'auto', NULL, 'manual', 'all', NULL, 20)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `secondaryImagePath`, `metaJson`) VALUES " +
                    "(1, 'movie:603', 'movie', 0, 'The Matrix', 'POSTER', 9.0, 10, 1, 'رائع', 1, " +
                    "NULL, NULL)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 18, true, MIGRATION_17_18).use { db ->
            db.query("SELECT `name`, `rulesJson` FROM `custom_lists` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("أفلامي", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            db.query("SELECT COUNT(*) FROM `custom_list_items`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "lists-migration-17-18-test.db"
    }
}
