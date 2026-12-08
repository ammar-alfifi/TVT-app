package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ج13: the hot queries read through an index, and the plan says so out loud.
 *
 * A `SCAN` over a table that grows with the user's library — `user_media`, `episodes`,
 * `custom_list_items`, `browse_items` — is the shape of a screen that gets slower every month, and
 * no unit test sees it: Room builds the same SQL either way. This test asks SQLite what it will do
 * (`EXPLAIN QUERY PLAN`) on an empty database whose schema is the real one, so the answer is a
 * property of the schema, not of the data.
 *
 * `SCAN … USING INDEX` is fine — that is a walk of an index that already answers the `ORDER BY`.
 * A bare `SCAN <big table>` is the failure.
 */
@RunWith(AndroidJUnit4::class)
class HotQueryIndexTest {

    private lateinit var db: TvDatabase

    @Before
    fun open() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() = db.close()

    @Test
    fun the_library_and_profile_shelves_never_scan_a_growing_table() {
        // Recorded, not guarded: «rated episodes» is an `OR` over three of the user's own columns,
        // one of them an expression (`TRIM(COALESCE(review, ''))`), and orders by a computed
        // `COALESCE`. SQLite cannot answer that from an index, and Room cannot declare the partial
        // index that would (the exported schema would stop matching). Its plan is printed here so
        // the cost stays visible; a future schema card can revisit it.
        RECORDED_SCANS.forEach { (name, sql) -> plan(name, sql) }
        val violations = DB_READS.flatMap { (name, sql) -> plan(name, sql) }
        org.junit.Assert.assertTrue(
            "These statements must be answered by an index. A bare SCAN means the query reads every " +
                "row the user owns — add the column to an index in the entity and a migration for it:\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    /** The plans are printed either way: the report quotes them as the evidence for the card. */
    private fun plan(name: String, sql: String): List<String> {
        val rows = mutableListOf<String>()
        db.openHelper.writableDatabase.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            val detail = cursor.getColumnIndexOrThrow("detail")
            while (cursor.moveToNext()) rows += cursor.getString(detail)
        }
        println("PROBE $name → ${rows.joinToString(" | ")}")
        return rows.filter { row ->
            val table = BIG_TABLES.firstOrNull { row.startsWith("SCAN $it") } ?: return@filter false
            // `SCAN x USING INDEX …` walks an index; only `SCAN x` (no USING) reads the heap.
            !row.contains("USING")
        }.map { row -> "$name: $row" }
    }

    private companion object {
        /** The one hot read SQLite answers by walking the table; see the test's comment. */
        val RECORDED_SCANS = mapOf(
            "rated episodes" to
                "SELECT * FROM episodes WHERE userRating IS NOT NULL OR isLiked = 1 " +
                "OR TRIM(COALESCE(review, '')) <> '' ORDER BY COALESCE(ratedAt, watchedAt, 0) DESC",
        )

        val BIG_TABLES = listOf("user_media", "episodes", "custom_list_items", "browse_items")

        /** The statements the plan names as hot, copied from the DAOs they run through. */
        val DB_READS = mapOf(
            // UserMediaDao.observeShowShelf: the whole table on purpose, but a heap walk is the
            // cheapest way to read it and there is no predicate to help.
            "watch log" to
                "SELECT * FROM episodes WHERE isWatched = 1 ORDER BY watchedAt DESC",
            "episodes of one show" to
                "SELECT * FROM episodes WHERE showId = 9 ORDER BY season, episode",
            "episodes missing artwork" to
                "SELECT * FROM episodes WHERE (title IS NULL OR TRIM(title) = '' OR stillPath IS NULL) " +
                "AND isWatched = 1 LIMIT 200",
            "one title" to
                "SELECT * FROM user_media WHERE mediaId = 9 AND mediaType = 'tv' LIMIT 1",
            "watchlist titles" to
                "SELECT * FROM user_media WHERE isInWatchlist = 1 ORDER BY updatedAt DESC",
            "rated titles" to
                "SELECT * FROM user_media WHERE userRating IS NOT NULL ORDER BY updatedAt DESC",
            "profile counters" to
                "SELECT COUNT(*) FROM user_media WHERE isWatched = 1 AND mediaType = 'movie'",
            "list items of one list" to
                "SELECT * FROM custom_list_items WHERE listId = 7 ORDER BY position ASC",
            "one list item" to
                "SELECT * FROM custom_list_items WHERE listId = 7 AND itemKey = 'movie:603' LIMIT 1",
            "lists in one folder" to
                "SELECT id FROM custom_lists WHERE folderId = 3",
            "browse page" to
                "SELECT * FROM browse_items WHERE label = 'movie:popular:ar' ORDER BY orderIndex ASC",
            "imdb votes of a page" to
                "SELECT * FROM imdb_ratings WHERE imdbId IN ('tt1', 'tt2')",
            "tmdb bridge of a page" to
                "SELECT * FROM external_ids_cache WHERE mediaId IN (1, 2, 3)",
        )
    }
}
