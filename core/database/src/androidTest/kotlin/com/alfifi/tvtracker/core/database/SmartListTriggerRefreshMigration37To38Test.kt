package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_37_38
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 37 → 38 refreshes triggers so episode IMDb caches also make smart lists stale. */
@RunWith(AndroidJUnit4::class)
class SmartListTriggerRefreshMigration37To38Test {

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
    fun episodeRatingAndExternalIdWritesBumpTheRevisionAfterMigration() {
        helper.createDatabase(TEST_DB, 37).close()

        helper.runMigrationsAndValidate(TEST_DB, 38, true, MIGRATION_37_38).use { db ->
            db.execSQL(
                "INSERT OR REPLACE INTO `external_ids_cache` (`mediaId`, `mediaType`, " +
                    "`imdbId`, `fetchedAt`) VALUES (1399, 'tv', 'tt0944947', 1)",
            )
            db.execSQL(
                "INSERT OR REPLACE INTO `episode_ratings` (`showImdbId`, `season`, `episode`, " +
                    "`imdbId`, `rating`, `fetchedAt`) VALUES ('tt0944947', 1, 1, 'tt1', 9.0, 1)",
            )
            db.query("SELECT `revision` FROM `smart_list_meta` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.getLong(0) >= 2L)
            }
        }
    }

    private companion object {
        const val TEST_DB = "smart-list-trigger-37-38.db"
    }
}
