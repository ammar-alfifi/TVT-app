package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_13_14
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that adds `metaJson` to `custom_list_items`.
 *
 * Version 14 is a plain additive `ALTER TABLE`: existing rows keep `NULL` (drawn without chips
 * until the next enrichment pass) and every personal value survives. This test prevents a
 * future rewrite of the migration into a table rebuild that drops or defaults-away any of the
 * item columns a list card depends on.
 */
@RunWith(AndroidJUnit4::class)
class ListsMigration13To14Test {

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
    fun v13ItemsKeepEveryValueAndStartWithoutMetaJson() {
        helper.createDatabase(TEST_DB, 13).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                    "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (1, 'قائمتي', 10, 0, 'cards', 'auto', 'manual', 'all', 20)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `customImageSource`) VALUES " +
                    "(1, 'movie:603', 'movie', 0, 'The Matrix', 'poster', 8.0, 30, 1, " +
                    "'رائع', 1, 'https://img.example/matrix.jpg')",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14).use { db ->
            db.query(
                "SELECT `title`, `personalRating`, `isLiked`, `review`, `reviewed`, " +
                    "`customImageSource`, `metaJson` FROM `custom_list_items` " +
                    "WHERE `listId` = 1 AND `itemKey` = 'movie:603'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("The Matrix", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
                assertEquals(1, cursor.getInt(2))
                assertEquals("رائع", cursor.getString(3))
                assertEquals(1, cursor.getInt(4))
                assertEquals("https://img.example/matrix.jpg", cursor.getString(5))
                assertNull(cursor.getString(6))
            }
            db.query("SELECT COUNT(*) FROM `custom_lists` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-lists-13-14.db"
    }
}
