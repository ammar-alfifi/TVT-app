package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_19_20
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade a phone that ran the **version 19** build must survive.
 *
 * Version 20 records the language every stored title was captured in, so the app can refresh the
 * ones that no longer match the setting. Both columns are nullable with no default: an existing
 * row keeps its text and simply reads as "language unknown" until the next pass rewrites it, which
 * is exactly what the app expects after this upgrade.
 */
@RunWith(AndroidJUnit4::class)
class LocalizationMigration19To20Test {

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
    fun v19SchemaMigratesAndValidates() {
        helper.createDatabase(TEST_DB, 19).use { db ->
            db.execSQL(
                "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                    "`isWatched`, `watchedAt`, `releaseDate`, `imdbRating`, `ratingSource`, " +
                    "`ratedAt`, `isAdult`, `genres`, `runtimeMinutes`, `createdAt`, `updatedAt`) " +
                    "VALUES (603, 'movie', 'المصفوفة', '/m.jpg', NULL, 8.5, NULL, 0, 1, 0, " +
                    "NULL, '1999-03-31', 8.7, 'IMDB', $STAMP, 0, '28,878', 136, $STAMP, $STAMP)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `subtitle`, `workTitle`, `imagePath`, `imageKind`, " +
                    "`personalRating`, `customImagePath`, `addedAt`, `isLiked`, `review`, " +
                    "`watchedDate`, `reviewed`, `secondaryImagePath`, `customImageSource`, " +
                    "`secondaryImageSource`, `metaJson`) VALUES (1, 'movie:603', 'MOVIE', 0, " +
                    "'المصفوفة', NULL, NULL, '/m.jpg', 'POSTER', 8.0, NULL, $STAMP, 0, NULL, " +
                    "NULL, 0, NULL, NULL, NULL, NULL)",
            )
        }

        // Room validates the migrated file against the exported version-20 schema; a mismatch here
        // is exactly what would crash a user's phone.
        helper.runMigrationsAndValidate(TEST_DB, 20, true, MIGRATION_19_20).use { db ->
            assertUserMediaSurvives(db)
            assertListItemSurvives(db)
        }
    }

    private fun assertUserMediaSurvives(db: SupportSQLiteDatabase) {
        db.query("SELECT `title`, `userRating`, `lang` FROM `user_media`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("المصفوفة", cursor.getString(0))
            assertEquals(8.5, cursor.getDouble(1), 0.0)
            assertNull("the language is unknown until the next pass", cursor.getString(2))
        }
    }

    private fun assertListItemSurvives(db: SupportSQLiteDatabase) {
        db.query("SELECT `title`, `personalRating`, `titleLang` FROM `custom_list_items`").use {
            cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("المصفوفة", cursor.getString(0))
            assertEquals(8.0, cursor.getDouble(1), 0.0)
            assertNull(cursor.getString(2))
        }
    }

    private companion object {
        const val TEST_DB = "localization-migration-19-20.db"
        const val STAMP = 1_700_000_000_000L
    }
}
