package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_32_33
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 32 → 33 lays the numbering spine and makes an episode id optional.
 *
 * Three promises are checked here, because each of them is silent when broken:
 * - no row of `episodes` is lost, and every column the web wire still reads (`seasonTotal`) comes
 *   through untouched;
 * - an id that was invented (negative) becomes NULL instead of a value a later write would trust;
 * - `episode_numbers` is seeded from the rows that exist, and `season_numbering` stays **empty**, so
 *   no counter can change on upgrade day.
 *
 * `runMigrationsAndValidate` proves the resulting schema equals the exported `33.json`.
 */
@RunWith(AndroidJUnit4::class)
class NumberingMigration32To33Test {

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
    fun rowsSurviveInventedIdsBecomeNullAndTheSpineIsSeeded() {
        helper.createDatabase(TEST_DB, 32).use { db ->
            insertEpisode(db, showId = 1396, season = 1, episode = 2, episodeId = -1_396_001_000_002L)
            insertEpisode(db, showId = 1396, season = 1, episode = 3, episodeId = 631_742L)
            insertEpisode(db, showId = 1399, season = 2, episode = 1, episodeId = 1_550_001L)
        }

        helper.runMigrationsAndValidate(TEST_DB, 33, true, MIGRATION_32_33).use { db ->
            assertEquals(3, count(db, "episodes"))

            // The id an import had to invent is gone; the one TMDB really issued is kept.
            assertNull("a negative id must not survive as a value", episodeIdOf(db, 1396, 1, 2))
            assertEquals(631_742L, episodeIdOf(db, 1396, 1, 3))
            assertEquals(1_550_001L, episodeIdOf(db, 1399, 2, 1))

            // The web wire writes and reads this column: it must still be there, with its value.
            assertEquals(13, seasonTotalOf(db, 1399, 2, 1))
            assertTrue("seasonTotal column is missing", hasColumn(db, "episodes", "seasonTotal"))
            assertTrue("noMetadataAt column is missing", hasColumn(db, "episodes", "noMetadataAt"))
            assertNull(noMetadataAtOf(db, 1396, 1, 3))

            // One spine cell per row that exists, deduplicated by the composite key.
            assertEquals(
                listOf("1396|tv|1|2", "1396|tv|1|3", "1399|tv|2|1"),
                numbers(db),
            )

            // Nothing is sealed on upgrade day: an unsealed season cannot move a counter.
            assertEquals(0, count(db, "season_numbering"))

            listOf("watchedAt", "showId", "isWatched", "isLiked", "userRating").forEach { column ->
                assertTrue(
                    "episodes index on $column is missing",
                    hasIndex(db, "episodes", "index_episodes_$column"),
                )
            }
        }
    }

    @Test
    fun aNullIdIsAcceptedByTheUpgradedTable() {
        helper.createDatabase(TEST_DB, 32).use { db ->
            insertEpisode(db, showId = 1396, season = 1, episode = 2, episodeId = 1L)
        }

        helper.runMigrationsAndValidate(TEST_DB, 33, true, MIGRATION_32_33).use { db ->
            db.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                    "`title`, `isWatched`, `isLiked`) VALUES (NULL, 1396, 'tv', 1, 9, NULL, 0, 0)",
            )

            assertEquals(2, count(db, "episodes"))
            assertNull(episodeIdOf(db, 1396, 1, 9))
            // The spine is seeded once, by the migration: a row written afterwards waits for the
            // resolver that owns the season, it is never added behind its back.
            assertEquals(listOf("1396|tv|1|2"), numbers(db))
        }
    }

    private fun insertEpisode(
        db: SupportSQLiteDatabase,
        showId: Long,
        season: Int,
        episode: Int,
        episodeId: Long,
    ) {
        db.execSQL(
            "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, `review`, " +
                "`seasonTotal`, `stillPath`) VALUES " +
                "($episodeId, $showId, 'tv', $season, $episode, 'الحلقة $episode', 1, 1, NULL, NULL, " +
                "0, NULL, 13, NULL)",
        )
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun episodeIdOf(db: SupportSQLiteDatabase, showId: Long, season: Int, episode: Int): Long? =
        db.query(
            "SELECT `episodeId` FROM `episodes` WHERE `showId` = ? AND `season` = ? AND `episode` = ?",
            arrayOf<Any>(showId, season, episode),
        ).use { cursor ->
            cursor.moveToFirst()
            if (cursor.isNull(0)) null else cursor.getLong(0)
        }

    private fun seasonTotalOf(db: SupportSQLiteDatabase, showId: Long, season: Int, episode: Int): Int =
        db.query(
            "SELECT `seasonTotal` FROM `episodes` WHERE `showId` = ? AND `season` = ? AND `episode` = ?",
            arrayOf<Any>(showId, season, episode),
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun noMetadataAtOf(db: SupportSQLiteDatabase, showId: Long, season: Int, episode: Int): Long? =
        db.query(
            "SELECT `noMetadataAt` FROM `episodes` " +
                "WHERE `showId` = ? AND `season` = ? AND `episode` = ?",
            arrayOf<Any>(showId, season, episode),
        ).use { cursor ->
            cursor.moveToFirst()
            if (cursor.isNull(0)) null else cursor.getLong(0)
        }

    private fun numbers(db: SupportSQLiteDatabase): List<String> =
        db.query(
            "SELECT `showId`, `mediaType`, `season`, `episode` FROM `episode_numbers` " +
                "ORDER BY `showId`, `season`, `episode`",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add("${cursor.getLong(0)}|${cursor.getString(1)}|${cursor.getInt(2)}|${cursor.getInt(3)}")
                }
            }
        }

    private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildList { while (cursor.moveToNext()) add(cursor.getString(name)) }.contains(column)
        }

    private fun hasIndex(db: SupportSQLiteDatabase, table: String, index: String): Boolean =
        db.query(
            "SELECT `name` FROM `sqlite_master` WHERE `type` = 'index' AND `tbl_name` = ?",
            arrayOf(table),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }.contains(index)
        }

    private companion object {
        const val TEST_DB = "numbering-migration-32-33.db"
    }
}
