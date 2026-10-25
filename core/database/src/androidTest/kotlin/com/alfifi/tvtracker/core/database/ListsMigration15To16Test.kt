package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_15_16
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade a phone that ran the **version 15** build must survive.
 *
 * Version 16 clears only the captured chips of episodes, because the old ones repeated the
 * series' IMDb score. Everything the user owns — the keys, titles, images, personal ratings and
 * reviews — must survive, and the other item kinds must keep their chips.
 */
@RunWith(AndroidJUnit4::class)
class ListsMigration15To16Test {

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
    fun v15SchemaMigratesAndKeepsUserData() {
        helper.createDatabase(TEST_DB, 15).use { db ->
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `secondaryImagePath`, `metaJson`) VALUES " +
                    "(1, 'movie:603', 'movie', 0, 'The Matrix', 'POSTER', 8.0, 10, 1, 'رائع', 1, '/sec.jpg', '{\"rating\":8.7}')",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `metaJson`) VALUES " +
                    "(1, 'tv:1399:s1:e1', 'episode', 1, 'Winter Is Coming', 'STILL', null, 20, 0, null, 0, '{\"rating\":9.2}')",
            )
        }

        // Room validates the migrated file against the exported version-16 schema; a mismatch
        // here is exactly what would crash a user's phone on the next launch.
        helper.runMigrationsAndValidate(TEST_DB, 16, true, MIGRATION_15_16).use { db ->
            db.query(
                "SELECT `itemKey`, `itemType`, `title`, `personalRating`, `isLiked`, `review`, " +
                    "`secondaryImagePath`, `metaJson` FROM `custom_list_items` ORDER BY `position`",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("movie:603", cursor.getString(0))
                assertEquals("{\"rating\":8.7}", cursor.getString(7))

                assertTrue(cursor.moveToNext())
                assertEquals("tv:1399:s1:e1", cursor.getString(0))
                assertEquals("episode", cursor.getString(1))
                assertEquals("the episode keeps its title", "Winter Is Coming", cursor.getString(2))
                assertEquals("the episode keeps its user data", null, cursor.getString(3))
                assertEquals(0, cursor.getInt(4))
                assertNull("the episode's stale chips are dropped", cursor.getString(7))
            }
        }
    }

    private companion object {
        const val TEST_DB = "lists-migration-15-16.db"
    }
}
