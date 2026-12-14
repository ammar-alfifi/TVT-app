package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_29_30
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that adds the shared `smart_item_snapshots` enrichment table.
 *
 * Version 30 only creates the derived table — no row is carried over, because a snapshot is
 * disposable enrichment, never a user fact. This test prevents the creation from touching
 * user rows: the list and its definition must survive untouched, and the new table starts empty.
 */
@RunWith(AndroidJUnit4::class)
class SmartListSnapshotMigration29To30Test {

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
    fun v29ListsSurviveAndSnapshotsStartEmpty() {
        helper.createDatabase(TEST_DB, 29).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                    "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (1, 'ذكية', 10, 0, 'cards', 'auto', 'manual', 'all', 20)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                    "`needsRepair`, `sourcePayload`, `createdAt`, `updatedAt`) " +
                    "VALUES (1, 1, '{}', 0, NULL, 10, 20)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 30, true, MIGRATION_29_30).use { db ->
            db.query("SELECT COUNT(*) FROM `smart_item_snapshots`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            db.query(
                "SELECT `payload` FROM `smart_list_definitions` WHERE `listId` = 1",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("{}", cursor.getString(0))
            }
            db.query("SELECT COUNT(*) FROM `custom_lists` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-smart-snapshot-29-30.db"
    }
}
