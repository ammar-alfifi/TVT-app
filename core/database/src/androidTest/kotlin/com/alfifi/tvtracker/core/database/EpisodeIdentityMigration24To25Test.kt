package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_24_25
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade that makes an episode's identity its season/episode pair.
 *
 * Version 25 keys `episodes` by (show, mediaType, season, episode) instead of TMDB's `episodeId`,
 * which every read had ignored anyway. The rows the user built must survive untouched; when the old
 * key allowed a duplicate, the two rows are merged field by field, because one may carry the watched
 * tick while the other carries the rating, the like, the review or the still.
 */
@RunWith(AndroidJUnit4::class)
class EpisodeIdentityMigration24To25Test {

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
    fun v24RowsKeepEveryValueAcrossTheKeyChange() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            db.execSQL(insert(watchedAt = WATCHED_AT, rating = 8.0, ratedAt = RATED_AT))
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(1, count(db))
            db.query(
                "SELECT `episodeId`, `title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, " +
                    "`seasonTotal`, `stillPath` FROM `episodes` WHERE `showId` = 9 " +
                    "AND `season` = 2 AND `episode` = 4",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(21L, cursor.getLong(0))
                assertEquals("Episode 4", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(WATCHED_AT, cursor.getLong(3))
                assertEquals(8.0, cursor.getDouble(4), 0.0)
                assertEquals(RATED_AT, cursor.getLong(5))
                assertEquals(10, cursor.getInt(6))
                assertEquals("/still-2x4.jpg", cursor.getString(7))
            }
        }
    }

    @Test
    fun duplicateSeasonEpisodeRowsMergeEveryFieldTheUserRecorded() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            // Two TMDB ids for the same episode: the row the old key allowed, the new one forbids.
            // The personal state is split across them — a score can be written without watching —
            // so picking either row whole would delete what the other one carried.
            db.execSQL(
                insert(
                    episodeId = 21,
                    watched = 0,
                    watchedAt = 0,
                    rating = 8.0,
                    ratedAt = RATED_AT,
                    liked = 1,
                    review = "مراجعة",
                    still = "/still-2x4.jpg",
                ),
            )
            db.execSQL(
                insert(
                    episodeId = 22,
                    watched = 1,
                    watchedAt = WATCHED_AT,
                    rating = null,
                    ratedAt = null,
                    liked = 0,
                    review = null,
                    still = null,
                ),
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(1, count(db))
            db.query(
                "SELECT `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, `review`, " +
                    "`stillPath` FROM `episodes`",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(WATCHED_AT, cursor.getLong(1))
                assertEquals(8.0, cursor.getDouble(2), 0.0)
                assertEquals(RATED_AT, cursor.getLong(3))
                assertEquals(1, cursor.getInt(4))
                assertEquals("مراجعة", cursor.getString(5))
                assertEquals("/still-2x4.jpg", cursor.getString(6))
            }
        }
    }

    @Test
    fun theLosingDuplicateStillDonatesItsLikeReviewAndStill() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            // The newer rating wins the row identity, but it arrived without a like, a review
            // or a still — those live only on the older duplicate and must survive the merge.
            db.execSQL(
                insert(
                    episodeId = 21,
                    watched = 0,
                    watchedAt = 0,
                    rating = 9.0,
                    ratedAt = RATED_AT + 100_000L,
                    liked = 0,
                    review = null,
                    still = null,
                ),
            )
            db.execSQL(
                insert(
                    episodeId = 22,
                    watched = 1,
                    watchedAt = WATCHED_AT,
                    rating = null,
                    ratedAt = null,
                    liked = 1,
                    review = "مراجعة قديمة",
                    still = "/still-old.jpg",
                ),
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(1, count(db))
            db.query(
                "SELECT `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, `review`, " +
                    "`stillPath` FROM `episodes`",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(WATCHED_AT, cursor.getLong(1))
                assertEquals(9.0, cursor.getDouble(2), 0.0)
                assertEquals(RATED_AT + 100_000L, cursor.getLong(3))
                assertEquals(1, cursor.getInt(4))
                assertEquals("مراجعة قديمة", cursor.getString(5))
                assertEquals("/still-old.jpg", cursor.getString(6))
            }
        }
    }

    @Test
    fun aSecondEpisodeOfTheSameSeasonIsNotFoldedIntoTheFirst() {
        helper.createDatabase(TEST_DB, 24).use { db ->
            db.execSQL(insert(episodeId = 21, episode = 4, watched = 1, watchedAt = WATCHED_AT))
            db.execSQL(insert(episodeId = 22, episode = 5, watched = 0, watchedAt = 0))
        }

        helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25).use { db ->
            assertEquals(2, count(db))
        }
    }

    private fun count(db: SupportSQLiteDatabase): Int =
        db.query("SELECT COUNT(*) FROM `episodes`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }

    @Suppress("LongParameterList") // one row, every column — the shape of the table.
    private fun insert(
        episodeId: Long = 21,
        episode: Int = 4,
        watched: Int = 1,
        watchedAt: Long = WATCHED_AT,
        rating: Double? = 8.0,
        ratedAt: Long? = RATED_AT,
        liked: Int = 1,
        review: String? = "A note",
        still: String? = "/still-2x4.jpg",
    ): String = "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
        "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, " +
        "`review`, `seasonTotal`, `stillPath`) VALUES ($episodeId, 9, 'tv', 2, $episode, " +
        "'Episode $episode', $watched, $watchedAt, ${rating ?: "NULL"}, ${ratedAt ?: "NULL"}, " +
        "$liked, ${review?.let { "'$it'" } ?: "NULL"}, 10, " +
        "${still?.let { "'$it'" } ?: "NULL"})"

    private companion object {
        const val TEST_DB = "episode-identity-migration-24-25.db"
        const val WATCHED_AT = 1_700_000_000_000L
        const val RATED_AT = 1_700_000_100_000L
    }
}
