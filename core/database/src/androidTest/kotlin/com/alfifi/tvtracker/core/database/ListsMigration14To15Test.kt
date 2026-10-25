package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_14_15
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade a phone that ran the **version 14** build must survive.
 *
 * Version 15 adds the saved view of a list — the column that holds how its items are ordered and
 * the column that holds which kind of item it shows. Both are app-only knobs with a default that
 * reproduces the old behaviour, so the migration must add the columns **without touching a single
 * row**: a list keeps its name, its items and its order, and simply starts in «ترتيبي» over «الكل».
 */
@RunWith(AndroidJUnit4::class)
class ListsMigration14To15Test {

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
    fun v14SchemaMigratesAndValidates() {
        helper.createDatabase(TEST_DB, 14).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `fieldsConfig`, " +
                    "`viewMode`, `coverMode`, `updatedAt`) VALUES " +
                    "(1, 'قائمتي', $CREATED_AT, 0, 'image,rating', 'cards', 'auto', $CREATED_AT)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `secondaryImagePath`) VALUES " +
                    "(1, 'movie:603', 'MOVIE', 0, 'The Matrix', 'POSTER', 8.0, $CREATED_AT, 1, 'رائع', 1, '/sec.jpg')",
            )
        }

        // Room validates the migrated file against the exported version-15 schema; a mismatch here
        // is exactly what would crash a user's phone.
        helper.runMigrationsAndValidate(TEST_DB, 15, true, MIGRATION_14_15).use { db ->
            db.query("SELECT `name`, `sortMode`, `typeFilter` FROM `custom_lists`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
                assertEquals("the list keeps the user's own order", "manual", cursor.getString(1))
                assertEquals("the list keeps showing every kind", "all", cursor.getString(2))
            }
            db.query("SELECT `itemKey`, `personalRating` FROM `custom_list_items`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("movie:603", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
            }
        }
    }

    @Test
    fun theMigratedListKeepsEveryRow() {
        helper.createDatabase(TEST_DB, 14).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `fieldsConfig`, " +
                    "`viewMode`, `coverMode`, `updatedAt`) VALUES " +
                    "(1, 'قائمتي', $CREATED_AT, 0, 'image,rating', 'cards', 'auto', $CREATED_AT)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 15, true, MIGRATION_14_15).use { db ->
            db.query("SELECT COUNT(*) FROM `custom_lists`").use { cursor ->
                cursor.moveToFirst()
                assertEquals("no row is lost or duplicated", 1, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "lists-migration-14-15.db"
        const val CREATED_AT = 1_700_000_000_000L
    }
}
