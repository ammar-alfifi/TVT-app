package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_18_19
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The exclusions table a phone that ran the version-18 build must gain without losing anything.
 *
 * The migration only adds a table, so the proof is twofold: the existing lists and their rules
 * survive untouched, and the new table accepts a hide and reports it back.
 */
@RunWith(AndroidJUnit4::class)
class ExclusionsMigration18To19Test {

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
    fun v18SchemaMigratesAndKeepsLists() {
        helper.createDatabase(TEST_DB, 18).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`, `rulesJson`) VALUES " +
                    "(41, 'قائمة ذكية', 1, 0, 'list', 'auto', 'manual', 'all', 0, " +
                    "'{\"minImdbRating\":8.0}')",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 19, true, MIGRATION_18_19).use { db ->
            db.query("SELECT `name`, `rulesJson` FROM `custom_lists` WHERE `id` = 41").use { cursor ->
                cursor.moveToFirst()
                assertEquals("قائمة ذكية", cursor.getString(0))
                assertEquals("{\"minImdbRating\":8.0}", cursor.getString(1))
            }

            db.execSQL(
                "INSERT INTO `custom_list_exclusions` (`listId`, `mediaType`, `mediaId`, " +
                    "`createdAt`) VALUES (41, 'movie', 941, 7)",
            )
            db.query("SELECT COUNT(*) FROM `custom_list_exclusions` WHERE `listId` = 41")
                .use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(1, cursor.getInt(0))
                }
        }
    }
}

/** The throwaway database every migration test creates and deletes. */
private const val TEST_DB = "migration-exclusions.db"
