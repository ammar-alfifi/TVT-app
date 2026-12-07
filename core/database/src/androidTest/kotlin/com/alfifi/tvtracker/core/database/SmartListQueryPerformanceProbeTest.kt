package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * د1-1: **the measurement, alone.** It changes no schema, no query and no behaviour; it seeds a
 * realistic volume, times the two statements the app runs and prints their `EXPLAIN QUERY PLAN`.
 *
 * The numbers are for the report only — an emulator's clock is noisy. The **decision** about indices
 * is read from the plan structure (a `SCAN` where an index should answer), never from milliseconds.
 *
 * The hub's cost is printed as `hub` = one preview per definition: that is what
 * `LibraryRepositoryImpl.observeLists` executes per emission, before and after the shared flow of
 * د1-3 (which changes how many *times* it runs per write, not the cost of one run).
 *
 * Volumes are the plan's: 5000 browse rows, 2000 library rows, 500 list rows, 5000 episodes and 5
 * definitions — sized so a real catalogue after the feeder looks like this.
 */
@RunWith(AndroidJUnit4::class)
class SmartListQueryPerformanceProbeTest {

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
    fun measure_the_plan_and_the_hub() = runBlocking {
        seed()
        val sqlite = db.openHelper.writableDatabase.query("SELECT sqlite_version()").use { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
        }
        println("PROBE sqlite_version=$sqlite rows=${rowCounts()}")

        DEFINITIONS.forEachIndexed { index, params ->
            val page = SmartListQuery.pagePlan(params)
            val preview = SmartListQuery.previewPlan(params)
            repeat(ROUNDS) {
                time("page#$index", page)
                time("preview#$index", preview)
            }
            println("PROBE plan page#$index")
            explain(page)
            println("PROBE plan preview#$index")
            explain(preview)
        }

        // What one emission of the hub costs today: a preview per smart definition.
        val hubMillis = DEFINITIONS.sumOf { params ->
            val started = System.nanoTime()
            db.smartListDao().readPreview(SmartListQuery.preview(params))
            (System.nanoTime() - started) / 1_000_000.0
        }
        println("PROBE hub = ${DEFINITIONS.size} previews, ${millis(hubMillis)} ms per emission")

        // And one page as the detail screen reads it, for the same reason.
        val pageMillis = DEFINITIONS.sumOf { params ->
            val started = System.nanoTime()
            db.smartListDao().readPage(SmartListQuery.page(params))
            (System.nanoTime() - started) / 1_000_000.0
        }
        println("PROBE detail = ${DEFINITIONS.size} pages, ${millis(pageMillis)} ms")
    }

    /**
     * م0: the same measurement over the volume the card names, and over **twenty** definitions.
     *
     * Two datasets, never mixed: [seed] is the original 5000-row baseline and [seedFeeder] is what a
     * refreshed catalogue looks like after the feeder ran (40,000 browse rows across the `smart|` and
     * `browse|` labels, 5,000 library rows, 20,000 episodes, 2,000 list rows, 20 definitions).
     */
    @Test
    fun measure_the_plan_after_the_feeder() = runBlocking {
        seedFeeder()
        println("PROBE-FEEDER rows=${rowCounts()}")

        FEEDER_DEFINITIONS.forEachIndexed { index, params ->
            val page = SmartListQuery.pagePlan(params)
            val preview = SmartListQuery.previewPlan(params)
            repeat(ROUNDS) {
                time("page#$index", page)
                time("preview#$index", preview)
            }
            println("PROBE-FEEDER sources page#$index=${sourceRefs(page.sql)}")
            println("PROBE-FEEDER plan page#$index")
            explain(page)
        }

        // The cost of one update after ك6: the write, the refresh of that one list (one full plan
        // read, because refreshed rows are stored in the list's order) and the panel's own read
        // (the stats table, one row per list).
        val oneDefinition = FEEDER_DEFINITIONS.first()
        repeat(ROUNDS) {
            val started = System.nanoTime()
            db.openHelper.writableDatabase.execSQL(
                "UPDATE `user_media` SET `updatedAt` = `updatedAt` + 1 WHERE `mediaId` = 7",
            )
            db.smartListDao().readPage(SmartListQuery.page(oneDefinition))
            val millis = (System.nanoTime() - started) / 1_000_000.0
            println("PROBE-FEEDER update+refresh ${millis(millis)} ms")
        }
        repeat(ROUNDS) {
            val started = System.nanoTime()
            db.smartListDao().observeAllStats().first()
            val millis = (System.nanoTime() - started) / 1_000_000.0
            println("PROBE-FEEDER panel ${millis(millis)} ms for ${FEEDER_DEFINITIONS.size} lists")
        }
    }

    /** How many times the flattening of the sources appears in one statement (a structural count). */
    private fun sourceRefs(sql: String): Int =
        Regex("FROM \\(\\s*SELECT mediaType, mediaId, title").findAll(sql).count()

    private fun time(label: String, plan: SmartListQuery.Plan) {
        val started = System.nanoTime()
        db.openHelper.writableDatabase.query(plan.toQuery()).use { cursor ->
            cursor.moveToFirst()
            while (cursor.moveToNext()) Unit
        }
        println("PROBE time $label ${millis((System.nanoTime() - started) / 1_000_000.0)} ms")
    }

    private fun explain(plan: SmartListQuery.Plan) {
        val query = SimpleSQLiteQuery("EXPLAIN QUERY PLAN ${plan.sql}", plan.args.toTypedArray())
        db.openHelper.writableDatabase.query(query).use { cursor ->
            val detail = cursor.getColumnIndex("detail")
            while (cursor.moveToNext()) println("PROBE plan   ${cursor.getString(detail)}")
        }
    }

    private fun millis(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun rowCounts(): String = "browse=${count("browse_items")} " +
        "userMedia=${count("user_media")} listItems=${count("custom_list_items")} " +
        "episodes=${count("episodes")} definitions=${count("smart_list_definitions")}"

    private fun count(table: String): Int =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    /** Five definitions over the same seeded catalogue, the way a real library holds them. */
    private val DEFINITIONS = listOf(
        SmartListQuery.Params(
            scope = SmartListScope.MOVIES,
            yearFrom = 2010,
            yearTo = 2020,
            minImdb = 8.0,
            excludedListId = 1,
        ),
        SmartListQuery.Params(
            scope = SmartListScope.SERIES,
            personalStatus = SmartListPersonalStatus.UNWATCHED,
            excludedListId = 2,
        ),
        SmartListQuery.Params(
            scope = SmartListScope.EPISODES,
            personalStatus = SmartListPersonalStatus.LIKED,
            excludedListId = 3,
        ),
        SmartListQuery.Params(
            scope = SmartListScope.WORKS,
            minMyRating = 7.0,
            sort = SmartListSort.RATING,
            excludedListId = 4,
        ),
        SmartListQuery.Params(
            scope = SmartListScope.WORKS,
            sort = SmartListSort.NAME,
            excludedListId = 5,
        ),
    )

    /** م0's dataset: the volume the card names, with twenty definitions over it. */
    private fun seedFeeder() {
        val write = db.openHelper.writableDatabase
        write.beginTransaction()
        try {
            // 40,000 browse rows: the feeder's own label plus the browse screen's, half each.
            (1..40_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                        "`title`, `posterPath`, `backdropPath`, `overview`, `releaseDate`, " +
                        "`imdbRating`, `imdbVotes`, `ratingSource`, `isAdult`, `genreIds`, " +
                        "`fetchedAt`) " +
                        "VALUES (?, ?, ?, ?, ?, NULL, NULL, NULL, ?, ?, NULL, NULL, 0, ?, 1)",
                    arrayOf<Any?>(
                        if (id % 2 == 0) "smart|feed" else "browse|feed",
                        id / 100,
                        id.toLong(),
                        if (id % 2 == 0) "movie" else "tv",
                        "Work $id",
                        "${1970 + id % 60}-05-01",
                        if (id % 3 == 0) 8.4 else 6.1,
                        "28,${18 + id % 5}",
                    ),
                )
            }
            (1..5_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                        "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                        "`isWatched`, `isAdult`, `genres`, `createdAt`, `updatedAt`) " +
                        "VALUES (?, ?, ?, NULL, NULL, ?, NULL, 0, 0, ?, 0, '18,35', ?, ?)",
                    arrayOf<Any?>(
                        id.toLong(),
                        if (id % 2 == 0) "movie" else "tv",
                        "Library $id",
                        if (id % 4 == 0) 7.5 else null,
                        if (id % 5 == 0) 1L else 0L,
                        id.toLong(),
                        id.toLong(),
                    ),
                )
            }
            (1..2_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                        "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                        "VALUES (?, ?, ?, ?, ?, 'POSTER', ?, 1, 0, 0)",
                    arrayOf<Any?>(
                        (id % 5) + 1L,
                        "movie:$id",
                        "movie",
                        id,
                        "List row $id",
                        if (id % 10 == 0) 9.0 else null,
                    ),
                )
            }
            (1..20_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                        "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`, " +
                        "`seasonTotal`) VALUES (?, ?, 'tv', ?, ?, ?, 0, NULL, NULL, ?, 10)",
                    arrayOf<Any?>(
                        id.toLong(),
                        (id % 500 + 1).toLong(),
                        (id / 100) + 1,
                        id % 100,
                        "Episode $id",
                        if (id % 5 == 0) 1L else 0L,
                    ),
                )
            }
            FEEDER_DEFINITIONS.forEachIndexed { index, _ ->
                write.execSQL(
                    "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                        "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                        "VALUES (?, ?, 1, ?, 'cards', 'auto', 'relevance', 'all', 1)",
                    arrayOf<Any?>(index + 1L, "Smart ${index + 1}", index),
                )
                write.execSQL(
                    "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                        "`needsRepair`, `sourcePayload`, `createdAt`, `updatedAt`) " +
                        "VALUES (?, 1, ?, 0, NULL, 1, 1)",
                    arrayOf<Any?>(index + 1L, encode(FEEDER_DEFINITIONS[index])),
                )
            }
            write.setTransactionSuccessful()
        } finally {
            write.endTransaction()
        }
    }

    /**
     * The twenty definitions of م0: every rule shape the app can store, so no rule hides behind
     * another. Five are the baseline's, the rest add one dimension each.
     */
    private val FEEDER_DEFINITIONS: List<SmartListQuery.Params> =
        (1..20).map { index ->
            val listId = index.toLong()
            when (index % 10) {
                0 -> SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = listId)
                1 -> SmartListQuery.Params(
                    scope = SmartListScope.SERIES,
                    yearFrom = 2010,
                    yearTo = 2020,
                    excludedListId = listId,
                )
                2 -> SmartListQuery.Params(
                    scope = SmartListScope.WORKS,
                    minImdb = 8.0,
                    excludedListId = listId,
                )
                3 -> SmartListQuery.Params(
                    scope = SmartListScope.MOVIES,
                    genreIds = listOf(28, 35),
                    excludedListId = listId,
                )
                4 -> SmartListQuery.Params(
                    scope = SmartListScope.WORKS,
                    minMyRating = 7.0,
                    sort = SmartListSort.RATING,
                    excludedListId = listId,
                )
                5 -> SmartListQuery.Params(
                    scope = SmartListScope.SERIES,
                    personalStatus = SmartListPersonalStatus.UNWATCHED,
                    sort = SmartListSort.NAME,
                    excludedListId = listId,
                )
                6 -> SmartListQuery.Params(
                    scope = SmartListScope.EPISODES,
                    personalStatus = SmartListPersonalStatus.LIKED,
                    excludedListId = listId,
                )
                7 -> SmartListQuery.Params(
                    scope = SmartListScope.MOVIES,
                    inLibrary = false,
                    memberOfListId = 3,
                    excludedListId = listId,
                )
                8 -> SmartListQuery.Params(
                    scope = SmartListScope.SERIES,
                    ratedWithinDays = 30,
                    nowMillis = 1_700_000_000_000L,
                    excludedListId = listId,
                )
                else -> SmartListQuery.Params(
                    scope = SmartListScope.WORKS,
                    watchedWithinDays = 7,
                    addedWithinDays = 30,
                    nowMillis = 1_700_000_000_000L,
                    sort = SmartListSort.ADDED,
                    excludedListId = listId,
                )
            }
        }

    private fun seed() {
        val write = db.openHelper.writableDatabase
        write.beginTransaction()
        try {
            // Browse: 5000 works, half movies and half series, with a mixed year/score spread so the
            // conditions actually filter rather than matching everything.
            (1..5_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                        "`title`, `posterPath`, `backdropPath`, `overview`, `releaseDate`, " +
                        "`imdbRating`, `imdbVotes`, `ratingSource`, `isAdult`, `fetchedAt`) " +
                        "VALUES ('seed', ?, ?, ?, ?, NULL, NULL, NULL, ?, ?, NULL, NULL, 0, 1)",
                    arrayOf<Any?>(
                        id / 100,
                        id.toLong(),
                        if (id % 2 == 0) "movie" else "tv",
                        "Work $id",
                        "${1970 + id % 60}-05-01",
                        if (id % 3 == 0) 8.4 else 6.1,
                    ),
                )
            }
            // Library: 2000 rows, a quarter of them rated, so «أدنى تقييمي» has something to read.
            (1..2_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                        "`backdropPath`, `userRating`, `review`, `isLiked`, `isInWatchlist`, " +
                        "`isWatched`, `isAdult`, `createdAt`, `updatedAt`) " +
                        "VALUES (?, ?, ?, NULL, NULL, ?, NULL, 0, 0, ?, 0, ?, ?)",
                    arrayOf<Any?>(
                        id.toLong(),
                        if (id % 2 == 0) "movie" else "tv",
                        "Library $id",
                        if (id % 4 == 0) 7.5 else null,
                        if (id % 5 == 0) 1L else 0L,
                        id.toLong(),
                        id.toLong(),
                    ),
                )
            }
            // Lists: 500 stored rows across 5 lists (a manual list of a real user, plus one row per
            // smart list, which is what a personal edit materialises).
            (1..500).forEach { id ->
                write.execSQL(
                    "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                        "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                        "VALUES (?, ?, ?, ?, ?, 'POSTER', ?, 1, 0, 0)",
                    arrayOf<Any?>(
                        (id % 5) + 1L,
                        "movie:$id",
                        "movie",
                        id,
                        "List row $id",
                        if (id % 10 == 0) 9.0 else null,
                    ),
                )
            }
            // Episodes: 5000 rows over 250 shows, a fifth of them liked so the episode rules match.
            (1..5_000).forEach { id ->
                write.execSQL(
                    "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, " +
                        "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`, " +
                        "`seasonTotal`) VALUES (?, ?, 'tv', ?, ?, ?, 0, NULL, NULL, ?, 10)",
                    arrayOf<Any?>(
                        id.toLong(),
                        (id % 250 + 1).toLong(),
                        (id / 100) + 1,
                        id % 100,
                        "Episode $id",
                        if (id % 5 == 0) 1L else 0L,
                    ),
                )
            }
            DEFINITIONS.forEachIndexed { index, _ ->
                write.execSQL(
                    "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                        "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                        "VALUES (?, ?, 1, ?, 'cards', 'auto', 'relevance', 'all', 1)",
                    arrayOf<Any?>(index + 1L, "Smart ${index + 1}", index),
                )
                write.execSQL(
                    "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                        "`needsRepair`, `sourcePayload`, `createdAt`, `updatedAt`) " +
                        "VALUES (?, 1, ?, 0, NULL, 1, 1)",
                    arrayOf<Any?>(index + 1L, encode(DEFINITIONS[index])),
                )
            }
            write.setTransactionSuccessful()
        } finally {
            write.endTransaction()
        }
    }

    /**
     * The stored payload of a definition, in the codec's own shape. Written by hand because this
     * module sits below `core:data`; the queries under measurement read the definition table only
     * through [SmartListQuery.REVISION_SQL], so the exact bytes do not take part in the timings.
     */
    private fun encode(params: SmartListQuery.Params): String =
        "{\"schemaVersion\":1,\"scope\":\"${params.scope.raw}\",\"conditions\":{}}"

    private companion object {
        /** Three runs, so one noisy first call cannot become the reported number. */
        const val ROUNDS = 3
    }
}
