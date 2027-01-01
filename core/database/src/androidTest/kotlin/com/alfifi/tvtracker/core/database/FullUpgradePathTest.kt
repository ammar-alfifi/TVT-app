package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole shipped chain in one open: a version-10 database to version 39.
 *
 * Version 10 is the oldest materializable schema (its export was recovered from the
 * historical v10 tree for this card; 12 was the previous floor, and the first tagged
 * release shipped version 25, also covered as its own sequence in
 * [SmartListDefinitionMigrationTest]). This test prevents a gap or reordering anywhere in
 * the 25-migration chain from reaching a user whose database then refuses to open:
 * representative list, library, episode and subscription rows are seeded at v10 and must
 * survive every step to the current schema.
 */
@RunWith(AndroidJUnit4::class)
class FullUpgradePathTest {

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
    fun v10DatabaseReaches39WithRepresentativeRowsIntact() {
        helper.createDatabase(TEST_DB, 10).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`) " +
                    "VALUES (1, 'قائمتي', 10, 0)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`) " +
                    "VALUES (1, 'movie:603', 'movie', 0, 'The Matrix', 'poster', 8.0, 30)",
            )
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `isLiked`, " +
                    "`isInWatchlist`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, " +
                    "`isAdult`, `createdAt`, `updatedAt`) " +
                    "VALUES (603, 'movie', 'The Matrix', 1, 0, 1, 120, 9.0, 150, 0, 100, 150)",
            )
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                    "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `seasonTotal`) " +
                    "VALUES (21, 9, 'tv', 2, 4, 'Episode 4', 1, 100, 8.0, 10)",
            )
            db.execSQL(
                "INSERT INTO `subscriptions` (`mediaId`, `mediaType`, `title`, " +
                    "`notifyNewSeason`, `notifyNewEpisodes`, `createdAt`) " +
                    "VALUES (9, 'tv', 'Show', 1, 1, 5)",
            )
        }

        helper.runMigrationsAndValidate(
            TEST_DB,
            39,
            true,
            *ALL_MIGRATIONS,
        ).use { db ->
            db.query("SELECT `name` FROM `custom_lists` WHERE `id` = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
            }
            db.query(
                "SELECT `title`, `personalRating` FROM `custom_list_items` " +
                    "WHERE `listId` = 1 AND `itemKey` = 'movie:603'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("The Matrix", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
            }
            db.query(
                "SELECT `isWatched`, `userRating`, `ratedAt` FROM `user_media` " +
                    "WHERE `mediaId` = 603",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(9.0, cursor.getDouble(1), 0.0)
                // A genuine in-app rating (ratedAt after createdAt) is not the fabricated
                // import stamp migration 20→21 clears, so it survives the whole chain.
                assertEquals(150L, cursor.getLong(2))
            }
            db.query(
                "SELECT `isWatched`, `userRating` FROM `episodes` WHERE `showId` = 9",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
            }
            db.query(
                "SELECT COUNT(*) FROM `notification_follows` WHERE `mediaId` = 9",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-full-upgrade.db"

        // Fully qualified on purpose: importing 25 migration objects trips the import
        // limits, and the chain reads top-to-bottom as the shipped order.
        val ALL_MIGRATIONS = arrayOf(
            com.alfifi.tvtracker.core.database.migration.MIGRATION_10_11,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_11_12,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_12_13,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_13_14,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_14_15,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_15_16,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_16_17,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_17_18,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_18_19,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_19_20,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_20_21,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_21_22,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_22_23,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_23_24,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_24_25,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_25_26,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_26_27,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_27_28,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_28_29,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_29_30,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_30_31,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_31_32,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_32_33,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_33_34,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_34_35,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_35_36,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_36_37,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_37_38,
            com.alfifi.tvtracker.core.database.migration.MIGRATION_38_39,
        )
    }
}
