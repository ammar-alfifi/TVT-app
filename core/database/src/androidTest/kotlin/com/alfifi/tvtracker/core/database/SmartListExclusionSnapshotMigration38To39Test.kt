package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_38_39
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 38 → 39 adds nullable hidden-work snapshot columns without touching existing exclusions. */
@RunWith(AndroidJUnit4::class)
class SmartListExclusionSnapshotMigration38To39Test {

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
    fun existingExclusionsSurviveWithNullSnapshots() {
        helper.createDatabase(TEST_DB, 38).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (9, 'ذكية', 1, 9, 'cards', 'auto', 'relevance', 'all', 1)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                    "VALUES (9, 'movie:278', 1)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 39, true, MIGRATION_38_39).use { db ->
            db.query(
                "SELECT `targetKey`, `title`, `imagePath` FROM `smart_list_exclusions` " +
                    "WHERE `listId` = 9",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("movie:278", cursor.getString(0))
                assertNull(cursor.getString(1))
                assertNull(cursor.getString(2))
            }
            // A new row can carry both snapshot columns under the migrated schema.
            db.execSQL(
                "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`, " +
                    "`title`, `imagePath`) VALUES (9, 'tv:1399', 2, 'العمل', '/poster.jpg')",
            )
            db.query(
                "SELECT `title`, `imagePath` FROM `smart_list_exclusions` " +
                    "WHERE `targetKey` = 'tv:1399'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("العمل", cursor.getString(0))
                assertEquals("/poster.jpg", cursor.getString(1))
            }
        }
    }

    private companion object {
        const val TEST_DB = "smart-list-exclusion-snapshot-38-39.db"
    }
}
