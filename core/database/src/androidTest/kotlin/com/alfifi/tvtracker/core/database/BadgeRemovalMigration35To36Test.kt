package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_35_36
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 35 → 36 removes the deleted badges feature's ledger only: the `badges` table is dropped and
 * every user-content row survives the migration untouched.
 */
@RunWith(AndroidJUnit4::class)
class BadgeRemovalMigration35To36Test {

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
    fun migrationDropsBadgesAndKeepsUserRows() {
        helper.createDatabase(TEST_DB, 35).use { db ->
            db.execSQL(
                "INSERT INTO `badges` (`badgeId`, `tier`, `unlockedAt`) " +
                    "VALUES ('first_list', 'bronze', 10)",
            )
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (1, 'قائمتي', 10, 0, 'list', 'auto', 'manual', 'all', 10)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 36, true, MIGRATION_35_36).use { db ->
            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'badges'",
            ).use { cursor ->
                assertFalse(cursor.moveToFirst())
            }
            db.query("SELECT `name` FROM `custom_lists` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "badge-removal-migration-35-36.db"
    }
}
