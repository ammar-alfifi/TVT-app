package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_28_29
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 28 → 29 adds the derived tables, their triggers and nothing else.
 *
 * Two halves are proved here: no user row moves (a definition and its exceptions survive their
 * topics), and the resulting schema matches the exported `29.json` byte for byte — the migration's
 * `CREATE TABLE` statements are copied from Room's generated implementation, and this is what keeps
 * them from drifting.
 *
 * The triggers are then exercised on the migrated database itself: every watched table bumps the
 * revision, because a migrated install must get the freshness signal its entities assume.
 */
@RunWith(AndroidJUnit4::class)
class SmartListSnapshotSchema28To29Test {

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
    fun theDerivedTablesAreEmptyAndEveryUserRowSurvives() {
        helper.createDatabase(TEST_DB, 28).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (9, 'ذكية', 1, 9, 'cards', 'auto', 'relevance', 'all', 1)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                    "`needsRepair`, `createdAt`, `updatedAt`) " +
                    "VALUES (9, 3, '{\"schemaVersion\":3}', 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                    "VALUES (9, 'movie:1', 1)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 29, true, MIGRATION_28_29).use { db ->
            assertEquals(1, count(db, "smart_list_definitions"))
            assertEquals(1, count(db, "smart_list_exclusions"))
            // Derived data starts empty: a list with no stats row is refreshed by its first read.
            assertEquals(0, count(db, "smart_list_results"))
            assertEquals(0, count(db, "smart_list_stats"))
            assertEquals(1, count(db, "smart_list_meta"))
        }
    }

    @Test
    fun everyWatchedTableBumpsTheRevision() {
        helper.createDatabase(TEST_DB, 28).use { /* only to create the old schema */ }
        helper.runMigrationsAndValidate(TEST_DB, 29, true, MIGRATION_28_29).use { db ->
            val start = revision(db)
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
                    "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (9, 'ذكية', 1, 9, 'cards', 'auto', 'relevance', 'all', 1)",
            )
            db.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                    "`title`, `isAdult`, `fetchedAt`) VALUES ('p', 0, 1, 'movie', 'Work', 0, 1)",
            )
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `isAdult`, `createdAt`, `updatedAt`) " +
                    "VALUES (1, 'movie', 'Work', NULL, NULL, 9.0, NULL, 0, 0, 0, 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                    "`title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`) " +
                    "VALUES (1, 1, 'tv', 1, 1, 'E1', 0, NULL, NULL, 0)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                    "VALUES (9, 'movie:1', 'movie', 0, 'Work', 'POSTER', NULL, 1, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                    "`needsRepair`, `createdAt`, `updatedAt`) " +
                    "VALUES (9, 3, '{\"schemaVersion\":3}', 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                    "VALUES (9, 'movie:1', 1)",
            )
            // Six tables, seven writes (the list row itself only counts once it changes the order).
            val afterWrites = revision(db)
            assertTrue("watched writes did not bump the revision", afterWrites >= start + 6)

            // The saved order is the seventh signal; a rename is deliberately not one.
            val beforeSort = revision(db)
            db.execSQL("UPDATE `custom_lists` SET `name` = 'اسم آخر' WHERE `id` = 9")
            assertEquals(beforeSort, revision(db))
            db.execSQL("UPDATE `custom_lists` SET `sortMode` = 'name' WHERE `id` = 9")
            assertTrue("a sort change did not bump the revision", revision(db) > beforeSort)
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun revision(db: SupportSQLiteDatabase): Long =
        db.query("SELECT `revision` FROM `smart_list_meta` WHERE `id` = 1").use { cursor ->
            cursor.moveToFirst()
            cursor.getLong(0)
        }

    private companion object {
        const val TEST_DB = "smart-list-28-29.db"
    }
}
