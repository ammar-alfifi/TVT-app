package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_20_21
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that removes rating dates previous web imports invented.
 *
 * Version 21 clears `ratedAt` only when it equals `createdAt` — the signature of the old importer,
 * which stamped both with the import time. A rating made inside the app keeps its later date, and
 * every rating value survives either way.
 */
@RunWith(AndroidJUnit4::class)
class RatingDateMigration20To21Test {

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
    fun v20SchemaClearsOnlyFabricatedRatingDates() {
        helper.createDatabase(TEST_DB, 20).use { db ->
            insertRow(db, mediaId = 1L, userRating = 8.0, ratedAt = STAMP, createdAt = STAMP)
            insertRow(db, mediaId = 2L, userRating = 7.0, ratedAt = RATED_IN_APP, createdAt = STAMP)
            insertRow(db, mediaId = 3L, userRating = null, ratedAt = STAMP, createdAt = STAMP)
        }

        helper.runMigrationsAndValidate(TEST_DB, 21, true, MIGRATION_20_21).use { db ->
            assertRatingDate(db, mediaId = 1L, rating = 8.0, ratedAt = null)
            assertRatingDate(db, mediaId = 2L, rating = 7.0, ratedAt = RATED_IN_APP)
            assertRatingDate(db, mediaId = 3L, rating = null, ratedAt = null)
        }
    }

    private fun insertRow(
        db: SupportSQLiteDatabase,
        mediaId: Long,
        userRating: Double?,
        ratedAt: Long?,
        createdAt: Long,
    ) {
        db.execSQL(
            "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `isLiked`, " +
                "`isInWatchlist`, `isWatched`, `isAdult`, `userRating`, `ratedAt`, " +
                "`createdAt`, `updatedAt`) " +
                "VALUES ($mediaId, 'movie', 'Title $mediaId', 0, 0, 1, 0, " +
                "${userRating ?: "NULL"}, ${ratedAt ?: "NULL"}, $createdAt, $createdAt)",
        )
    }

    private fun assertRatingDate(
        db: SupportSQLiteDatabase,
        mediaId: Long,
        rating: Double?,
        ratedAt: Long?,
    ) {
        db.query(
            "SELECT `userRating`, `ratedAt` FROM `user_media` WHERE `mediaId` = $mediaId",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            if (rating == null) {
                assertTrue(cursor.isNull(0))
            } else {
                assertEquals(rating, cursor.getDouble(0), 0.0)
            }
            if (ratedAt == null) {
                assertTrue(cursor.isNull(1))
            } else {
                assertEquals(ratedAt, cursor.getLong(1))
            }
        }
    }

    private companion object {
        const val TEST_DB = "rating-date-migration-20-21.db"
        const val STAMP = 1_700_000_000_000L
        const val RATED_IN_APP = STAMP + 60_000L
    }
}
