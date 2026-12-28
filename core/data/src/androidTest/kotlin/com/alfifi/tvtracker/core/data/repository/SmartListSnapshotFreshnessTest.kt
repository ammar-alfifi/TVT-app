package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.data.mapper.SmartListDefinitionCodec
import com.alfifi.tvtracker.core.data.mapper.toResultEntity
import com.alfifi.tvtracker.core.database.TvDatabase
import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.migration.SmartListDerivedSchema
import com.alfifi.tvtracker.core.domain.format.arabicCollator
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.time.Clock
import java.util.UUID

/**
 * The snapshot's one contract (ك6): **no reader ever sees a row older than the last write**.
 *
 * Every write here is a raw `execSQL`, deliberately bypassing the app's own repositories: the
 * derived table must follow the database itself, not a call site that remembered to say so. After
 * each write the page is compared row by row with what the plan answers *right now*.
 */
@RunWith(AndroidJUnit4::class)
class SmartListSnapshotFreshnessTest {

    private lateinit var context: Context
    private lateinit var db: TvDatabase
    private lateinit var repository: SmartListRepository
    private val filter = FakeContentFilter()
    private val listIds = mutableListOf<Long>()

    @Before
    fun open() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
        openDatabase()
    }

    @After
    fun close() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    private fun openDatabase() {
        // The triggers are the database's own signal, so the test installs the same callback the
        // app does — otherwise a raw write would never bump the revision.
        db = Room.databaseBuilder(context, TvDatabase::class.java, DB_NAME)
            .addCallback(SmartListDerivedSchema.callback)
            .allowMainThreadQueries()
            .build()
        repository = repositoryOn(db)
    }

    private fun repositoryOn(database: TvDatabase): SmartListRepository = SmartListRepositoryImpl(
        smartListDao = database.smartListDao(),
        customListDao = database.customListDao(),
        transactionRunner = RoomTransactionRunner(database),
        contentFilter = filter,
        catalogSource = SmartListCatalogSource(
            tmdbApi = unused("TmdbApi") as TmdbApi,
            browseDao = database.browseDao(),
            ratingsRepository = unused("RatingsRepository") as RatingsRepository,
            transactionRunner = { block -> block() },
            clock = Clock.systemUTC(),
        ),
    )

    // ---- the contract ---------------------------------------------------------------------

    @Test
    fun a_newly_created_all_works_list_materialises_its_matching_rows() = runBlocking {
        repeat(40) { index ->
            feed(
                id = 900_000L + index,
                type = if (index % 2 == 0) "movie" else "tv",
                title = "عمل $index",
            )
        }

        val listId = repository.create("كل الأعمال", null, SmartListDefinition.ALL)
        val page = repository.observePage(listId, 0, 200).first()

        assertEquals(40, page.totalCount)
        assertEquals(40, page.items.size)
    }

    @Test
    fun a_raw_personal_write_is_visible_to_the_next_read() = runBlocking {
        personal(id = 1, type = "movie")
        personal(id = 2, type = "movie")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `userRating` = 9.5, `review` = 'بعد الكتابة' WHERE `mediaId` = 1",
        )

        val page = awaitPlan(listId)
        assertEquals(9.5, page.items.single { it.itemKey == "movie:1" }.personalRating ?: 0.0, 0.0)
        assertEquals("بعد الكتابة", page.items.single { it.itemKey == "movie:1" }.review)
    }

    @Test
    fun a_raw_catalog_insert_is_visible_to_the_next_read() = runBlocking {
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        feed(id = 900_001, type = "movie", title = "وصل للتو")

        val page = awaitPlan(listId)
        assertEquals(listOf("movie:900001"), page.items.map { it.itemKey })
    }

    @Test
    fun a_catalog_dao_replace_insert_is_visible_to_the_next_read() = runBlocking {
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        // The real catalog path writes through Room's INSERT OR REPLACE, whose conflict policy
        // used to reset the revision trigger row instead of bumping it.
        db.browseDao().insertAll(
            listOf(
                BrowseItemEntity(
                    label = "smart|catalog-test",
                    orderIndex = 1,
                    mediaId = 900_002,
                    mediaType = "movie",
                    title = "وصل من الكتالوج",
                    posterPath = null,
                    backdropPath = null,
                    overview = null,
                    releaseDate = null,
                    isAdult = false,
                    fetchedAt = 2,
                ),
            ),
        )

        val page = awaitPlan(listId)
        assertEquals(listOf("movie:900002"), page.items.map { it.itemKey })
    }

    @Test
    fun a_change_of_the_saved_order_reorders_the_next_read() = runBlocking {
        personal(id = 1, type = "movie")
        db.openHelper.writableDatabase.execSQL("UPDATE `user_media` SET `title` = 'ب' WHERE `mediaId` = 1")
        personal(id = 2, type = "movie")
        db.openHelper.writableDatabase.execSQL("UPDATE `user_media` SET `title` = 'أ' WHERE `mediaId` = 2")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        val byRating = awaitPlan(listId)

        db.openHelper.writableDatabase.execSQL(
            "UPDATE `custom_lists` SET `sortMode` = 'name' WHERE `id` = $listId",
        )

        val byName = awaitPlan(listId)
        // The same rows, in the order the plan now answers with — because the ranks were rebuilt.
        assertEquals(listOf("movie:2", "movie:1"), byName.items.map { it.itemKey })
        assertEquals(byRating.items.map { it.itemKey }.toSet(), byName.items.map { it.itemKey }.toSet())
    }

    @Test
    fun a_change_of_the_definition_or_an_exception_is_visible_to_the_next_read() = runBlocking {
        personal(id = 1, type = "movie")
        personal(id = 2, type = "movie")
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `releaseDate` = '1990-01-01' WHERE `mediaId` = 1",
        )
        // A work with no release date cannot match a year rule at all: the plan answers "unknown",
        // and «صادق» is that it stays out. Give the second row a year so the rule has one match.
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `releaseDate` = '2020-01-01' WHERE `mediaId` = 2",
        )
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        assertEquals(2, awaitPlan(listId).items.size)

        // A rule narrows the list (definition write, straight to the table).
        db.smartListDao().upsertDefinition(
            definitionRow(
                listId,
                SmartListDefinition(scope = SmartListScope.MOVIES).copy(
                    conditions = SmartListDefinition.ALL.conditions.copy(yearFrom = 2000),
                ),
            ),
        )
        assertEquals(listOf("movie:2"), awaitPlan(listId).items.map { it.itemKey })

        // An exception hides the last row.
        db.smartListDao().insertException(
            SmartListExclusionEntity(listId = listId, targetKey = "movie:2", createdAt = 1),
        )
        assertEquals(emptyList<String>(), awaitPlan(listId).items.map { it.itemKey })
    }

    @Test
    fun a_definition_this_build_cannot_read_gets_no_snapshot_and_no_counts() = runBlocking {
        personal(id = 1, type = "movie")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        // A payload written by a newer build: the list is «تحتاج إصلاح», not an invented rule.
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `smart_list_definitions` SET `payload` = '{\"schemaVersion\":99}', " +
                "`needsRepair` = 1, `sourcePayload` = '{\"schemaVersion\":99}' " +
                "WHERE `listId` = $listId",
        )

        assertEquals(null, repository.stats(listId))
        assertEquals(0, count("smart_list_results"))
        assertEquals(0, count("smart_list_stats"))
    }

    @Test
    fun deleting_the_list_takes_its_snapshot_with_it() = runBlocking {
        personal(id = 1, type = "movie")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)
        assertTrue(repository.stats(listId)!!.totalCount > 0)

        db.openHelper.writableDatabase.execSQL("DELETE FROM `custom_lists` WHERE `id` = $listId")

        assertEquals(0, count("smart_list_results"))
        assertEquals(0, count("smart_list_stats"))
        assertEquals(null, repository.stats(listId))
    }

    @Test
    fun a_new_boot_refreshes_before_its_first_read() = runBlocking {
        personal(id = 1, type = "movie")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        // A stale row that no watched table explains: only a boot refresh can restore it.
        db.openHelper.writableDatabase.execSQL("UPDATE `smart_list_results` SET `title` = 'STALE'")
        db.close()
        openDatabase()

        val page = awaitPlan(listId)
        assertTrue(page.items.none { it.title == "STALE" })
    }

    @Test
    fun the_stats_row_follows_the_plan_counts() = runBlocking {
        personal(id = 1, type = "movie")
        personal(id = 2, type = "tv")
        val listId = list(SmartListDefinition())
        awaitPlan(listId)

        val stats = repository.stats(listId)!!
        val plan = planRows(listId)
        assertEquals(plan.size, stats.totalCount)
        assertEquals(plan.count { it.season == null && it.mediaType == "movie" }, stats.movieCount)
        assertEquals(plan.count { it.season == null && it.mediaType != "movie" }, stats.seriesCount)
        assertEquals(plan.count { it.season != null }, stats.episodeCount)
        assertEquals(plan.firstOrNull()?.posterPath, stats.coverPath)
        assertNotNull(db.smartListDao().stats(listId))
    }

    /**
     * The structural half of ك6: a page read touches the derived table only.
     *
     * The plan's own query is the refresh; the screen's read must be one range over the index,
     * with no source table and no grouping in it at all.
     */
    @Test
    fun the_page_read_is_one_indexed_range_over_the_derived_table() {
        val plan = explain(
            "SELECT * FROM `smart_list_results` WHERE `listId` = 1 " +
                "ORDER BY `sortRank` ASC LIMIT 200 OFFSET 0",
        )

        assertTrue(
            "the page read does not use the rank index: $plan",
            plan.any { it.contains("index_smart_list_results_listId_sortRank") },
        )
        val sources = listOf("browse_items", "user_media", "episodes", "custom_list_items")
        sources.forEach { table ->
            assertTrue("the page read still scans $table: $plan", plan.none { it.contains(table) })
        }
        assertTrue("the page read sorts in a temp tree: $plan", plan.none { it.contains("TEMP B-TREE") })
    }

    private fun explain(sql: String): List<String> =
        db.query("EXPLAIN QUERY PLAN $sql", emptyArray()).use { cursor ->
            val detail = cursor.getColumnIndex("detail")
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(detail))
            }
        }

    @Test
    fun a_search_finds_a_row_outside_the_window_and_reports_its_own_total() = runBlocking {
        (1..60).forEach { id -> feed(id = id.toLong(), type = "movie", title = if (id == 57) "الأوديسة" else "Film $id") }
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)

        // A window of ten rows does not even contain the row; the search must still find it.
        val window = repository.observePage(listId, 0, 10).first()
        assertEquals(10, window.items.size)
        assertTrue(window.items.none { it.title == "الأوديسة" })

        // Folded both ways: the hamza is stripped from both sides, so a query typed without it
        // finds a title stored with it. (ة → ه is not a decomposition; that pair stays distinct.)
        val hit = repository.observePage(listId, 0, 10, query = "الاوديسة").first()
        assertEquals(listOf("الأوديسة"), hit.items.map { it.title })
        // The count under a search is the matches', not the list's 60.
        assertEquals(1, hit.totalCount)
        assertEquals(false, hit.items.size < hit.totalCount)

        // Two matches are two, and the window still holds them all.
        val several = repository.observePage(listId, 0, 30, query = "film 5").first()
        assertTrue(several.items.isNotEmpty())
        assertEquals(several.items.size, several.totalCount)

        // A blank query is the whole list again.
        assertEquals(60, repository.observePage(listId, 0, 100).first().totalCount)
    }

    @Test
    fun a_name_ordered_snapshot_uses_the_apps_arabic_comparator() = runBlocking {
        // The four spellings a reader treats as one letter, plus a diacritic.
        val titles = listOf("ب", "إياد", "احمد", "أمل", "آية")
        titles.forEachIndexed { index, title ->
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                    "`title`, `isAdult`, `fetchedAt`) VALUES ('p', 0, ${index + 1}, 'movie', " +
                    "'$title', 0, 1)",
            )
        }
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `custom_lists` SET `sortMode` = 'name' WHERE `id` = $listId",
        )

        val page = awaitPlan(listId)

        // The manual list's own comparator over the same titles — one source, two readers.
        val expected = titles.sortedWith(compareBy(arabicCollator) { it })
        assertEquals(expected, page.items.map { it.title })
    }

    @Test
    fun the_visible_rows_are_enriched_once_into_a_shared_snapshot() = runBlocking {
        (1..3).forEach { id -> feed(id = id.toLong(), type = "movie", title = "Film $id") }
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)
        val enrichment = ListEnrichmentRepositoryImpl(
            customListDao = db.customListDao(),
            smartListDao = db.smartListDao(),
            resolver = object : ListItemResolver {
                override suspend fun resolve(ref: ListItemRef): ListItemSnapshot? =
                    ListItemSnapshot(
                        title = "من الكتالوج",
                        meta = ListMeta(rating = 8.4, overview = "ملخص"),
                    ).takeIf { ref is ListItemRef.Movie }
            },
        )

        // Only the drawn window is asked for: here two of three rows.
        val filled = enrichment.enrichSmartList(listId, window = 2, limit = 40)

        assertEquals(2, filled)
        assertEquals(2, count("smart_item_snapshots"))
        // The page now carries the filled chips and keeps the row's own title.
        val page = repository.observePage(listId, 0, Int.MAX_VALUE).first()
        assertEquals("Film 1", page.items.first().title)
        // The row already knows its public score (the feed wrote it), so the snapshot never
        // overwrites it; it only fills what the row is silent about.
        assertEquals(7.0, page.items.first().meta?.rating ?: 0.0, 0.0)
        assertEquals("ملخص", page.items.first().meta?.overview)
        // The third row was outside the window, so nothing was resolved for it: the overview it
        // never had stays absent, while the first two carry the snapshot's.
        assertEquals(null, page.items.last().meta?.overview)
        // A second pass has nothing left inside the window to ask for.
        assertEquals(0, enrichment.enrichSmartList(listId, window = 2, limit = 40))
    }

    @Test
    fun an_unanswered_resolver_leaves_the_rows_exactly_as_they_were() = runBlocking {
        feed(id = 1, type = "movie", title = "Film 1")
        val listId = list(SmartListDefinition(scope = SmartListScope.MOVIES))
        awaitPlan(listId)
        val offline = ListEnrichmentRepositoryImpl(
            customListDao = db.customListDao(),
            smartListDao = db.smartListDao(),
            resolver = object : ListItemResolver {
                override suspend fun resolve(ref: ListItemRef): ListItemSnapshot? = null
            },
        )

        assertEquals(0, offline.enrichSmartList(listId, window = 10, limit = 40))
        assertEquals(0, count("smart_item_snapshots"))
        assertEquals(listOf("Film 1"), repository.observePage(listId, 0, 10).first().items.map { it.title })
    }

    /**
     * D-A2: the size of the derived tables at the shape the plan refused to cap.
     *
     * Prints one `PROBE` line per step so the number reaches the report; the assertions only check
     * that the counts are what was asked for.
     */
    @Test
    fun ten_lists_of_five_thousand_rows_print_the_database_size() = runBlocking {
        val works = 5_000
        db.openHelper.writableDatabase.beginTransaction()
        (1..works).forEach { id ->
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, " +
                    "`title`, `posterPath`, `releaseDate`, `imdbRating`, `isAdult`, `genreIds`, " +
                    "`fetchedAt`) VALUES " +
                    "('p', 0, $id, 'movie', 'Film $id', '/p$id.jpg', '2020-01-01', 7.0, 0, '28', 1)",
            )
        }
        db.openHelper.writableDatabase.setTransactionSuccessful()
        db.openHelper.writableDatabase.endTransaction()

        val before = databaseBytes()
        val ids = (1..10).map { number ->
            list(SmartListDefinition(scope = SmartListScope.MOVIES), name = "قائمة $number")
        }
        ids.forEach { id -> awaitPlan(id) }
        ids.forEach { id -> assertEquals(works, repository.stats(id)!!.totalCount) }

        // The two reads the app actually makes once the snapshot exists: one indexed page, and the
        // hub's one row per list. They are timed here, on the same data, because the plan's own
        // probe now measures the *refresh* the desktop path no longer runs.
        val page = ids.first()
        // Three subscriptions each — the screen subscribes once per list, and Room runs the query
        // on subscribe, so the middle value is the one a user can feel.
        val pageMs = (1..3).map { timeMs { repository.observePage(page, 0, SMART_PAGE_SIZE).first() } }
            .sorted()[1]
        val statsMs = (1..3).map { timeMs { repository.observeStats().first() } }.sorted()[1]
        println("PROBE derived_rows=${count("smart_list_results")} lists=${ids.size} works=$works")
        println("PROBE database_bytes=$before -> ${databaseBytes()}")
        println("PROBE time snapshot_page=$pageMs ms (page of $SMART_PAGE_SIZE of $works)")
        println("PROBE time snapshot_hub_stats=$statsMs ms (${ids.size} lists)")
    }

    // ---- helpers ---------------------------------------------------------------------------

    /** Reads the page and asserts it equals the plan row by row, in order. */
    private suspend fun awaitPlan(listId: Long) = repository.observePage(listId, 0, Int.MAX_VALUE).first()
        .also { page -> assertEquals(planKeys(listId), page.items.map { it.itemKey }) }

    private suspend fun planKeys(listId: Long): List<String> =
        orderedPlanRows(listId).mapIndexed { rank, row ->
            row.toResultEntity(listId, rank).targetKey
        }

    /** The plan's rows in the order a snapshot would rank them (a name order is Kotlin's, ع4). */
    private suspend fun orderedPlanRows(
        listId: Long,
    ): List<com.alfifi.tvtracker.core.database.dao.SmartListItemRow> {
        val rows = planRows(listId)
        val sort = db.customListDao().get(listId)?.sortMode
            ?.let { ListSortMode.fromRaw(it) }
        return if (sort == ListSortMode.NAME) {
            rows.sortedWith(compareBy(arabicCollator) { it.title.orEmpty() })
        } else {
            rows
        }
    }

    private suspend fun planRows(listId: Long): List<com.alfifi.tvtracker.core.database.dao.SmartListItemRow> {
        val row = db.smartListDao().definition(listId)
        val definition = SmartListDefinitionCodec.decode(row?.payload) ?: SmartListDefinition.ALL
        val sort = db.customListDao().get(listId)?.sortMode
            ?.let { ListSortMode.fromRaw(it) }
            ?: ListSortMode.MANUAL
        return db.smartListDao().readPage(
            SmartListQuery.page(
                SmartListQuery.Params(
                    scope = definition.scope,
                    yearFrom = definition.conditions.yearFrom,
                    yearTo = definition.conditions.yearTo,
                    minImdb = definition.conditions.minImdbRating,
                    maxImdb = definition.conditions.maxImdbRating,
                    minMyRating = definition.conditions.minMyRating,
                    watchState = definition.conditions.watchState,
                    inWatchlist = definition.conditions.inWatchlist,
                    liked = definition.conditions.liked,
                    reviewed = definition.conditions.reviewed,
                    genreIds = definition.conditions.genreIds.sorted(),
                    maxMyRating = definition.conditions.maxMyRating,
                    unratedOnly = definition.conditions.unratedOnly,
                    watchedWithinDays = definition.conditions.watchedWithinDays,
                    addedWithinDays = definition.conditions.addedWithinDays,
                    ratedWithinDays = definition.conditions.ratedWithinDays,
                    inLibrary = definition.conditions.inLibrary,
                    memberOfListId = definition.conditions.memberOfListId,
                    showId = definition.conditions.showId,
                    seasonNumber = definition.conditions.seasonNumber,
                    animeOnly = definition.conditions.animeOnly,
                    nowMillis = System.currentTimeMillis(),
                    hideAdult = filter.hideAdult.value,
                    excludedListId = listId,
                    sort = sort.toSmartSort() ?: SmartListSort.RELEVANCE,
                    offset = 0,
                    limit = Int.MAX_VALUE,
                ),
            ),
        )
    }

    @Test
    fun a_name_ordered_top_n_keeps_identity_order_for_collator_equal_titles() = runBlocking {
        feed(id = 1, type = "movie", title = "امل")
        feed(id = 2, type = "movie", title = "أمل")
        feed(id = 3, type = "movie", title = "ب")
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(limit = 2),
        )
        val listId = list(definition, name = "أفضل 2 اسماً")
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `custom_lists` SET `sortMode` = 'name' WHERE `id` = $listId",
        )

        val page = repository.observePage(listId, 0, Int.MAX_VALUE).first()
        assertEquals(listOf("movie:1", "movie:2"), page.items.map { it.itemKey })
        assertEquals(2, page.totalCount)
    }

    @Test
    fun a_legacy_anime_only_series_list_keeps_its_anime_series() = runBlocking {
        feed(id = 1, type = "tv", title = "أعمال عادية")
        feed(id = 2, type = "tv", title = "أنمي")
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `browse_items` SET `genreIds` = '16', `originCountries` = 'JP', " +
                "`originalLanguage` = 'ja' WHERE `mediaId` = 2",
        )
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(animeOnly = true),
        )
        val listId = list(definition, name = "مسلسلات أنمي")

        val page = repository.observePage(listId, 0, Int.MAX_VALUE).first()
        assertEquals(listOf("tv:2"), page.items.map { it.itemKey })
    }

    @Test
    fun a_public_rating_top_n_keeps_the_correct_rows_and_order() = runBlocking {
        feed(id = 1, type = "movie", title = "A")
        feed(id = 2, type = "movie", title = "B")
        feed(id = 3, type = "movie", title = "C")
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `browse_items` SET `imdbRating` = 7.0 WHERE `mediaId` = 1",
        )
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `browse_items` SET `imdbRating` = 9.0 WHERE `mediaId` = 2",
        )
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `browse_items` SET `imdbRating` = 8.0 WHERE `mediaId` = 3",
        )
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(limit = 2),
        )
        val listId = list(definition, name = "أفضل 2 تقييماً عاماً")
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `custom_lists` SET `sortMode` = 'public_rating' WHERE `id` = $listId",
        )

        val page = repository.observePage(listId, 0, Int.MAX_VALUE).first()
        assertEquals(listOf("movie:2", "movie:3"), page.items.map { it.itemKey })
        assertEquals(2, page.totalCount)
    }

    @Test
    fun a_top_n_definition_materialises_and_counts_only_its_first_rows() = runBlocking {
        feed(id = 1, type = "movie", title = "A")
        feed(id = 2, type = "movie", title = "B")
        feed(id = 3, type = "movie", title = "C")
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(limit = 2),
        )
        val listId = list(definition, name = "أفضل 2")

        val page = repository.observePage(listId).first()
        assertEquals(2, page.totalCount)
        assertEquals(listOf("movie:1", "movie:2"), page.items.map { it.itemKey })
        val preview = repository.preview(definition, listId, SmartListSort.RELEVANCE)
        assertEquals(2, preview.itemCount)
        val stats = repository.stats(listId)
        assertEquals(2, stats?.totalCount)
    }

    private suspend fun list(
        definition: SmartListDefinition,
        name: String = "قائمة",
    ): Long {
        val listId = db.customListDao().upsertList(
            CustomListEntity(
                name = name,
                description = null,
                coverUrl = null,
                createdAt = 1,
                sortOrder = listIds.size + 1,
                updatedAt = 1,
                sortMode = CustomListEntity.SORT_MODE_MANUAL,
                sourceId = UUID.randomUUID().toString(),
            ),
        )
        db.smartListDao().upsertDefinition(definitionRow(listId, definition))
        listIds += listId
        return listId
    }

    private fun definitionRow(listId: Long, definition: SmartListDefinition) =
        SmartListDefinitionEntity(
            listId = listId,
            schemaVersion = definition.schemaVersion,
            payload = SmartListDefinitionCodec.encode(definition),
            needsRepair = false,
            sourcePayload = null,
            createdAt = 1,
            updatedAt = 1,
        )

    private fun personal(id: Long, type: String) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, `backdropPath`, " +
            "`userRating`, `review`, `isLiked`, `isInWatchlist`, `isWatched`, `isAdult`, " +
            "`createdAt`, `updatedAt`) VALUES (?, ?, ?, NULL, NULL, NULL, NULL, 0, 0, 0, 0, 1, 1)",
        arrayOf<Any?>(id, type, "Work $id"),
    )

    private fun feed(id: Long, type: String, title: String) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, `title`, " +
            "`posterPath`, `releaseDate`, `imdbRating`, `isAdult`, `genreIds`, `fetchedAt`) " +
            "VALUES ('p', 0, ?, ?, ?, NULL, '2020-01-01', 7.0, 0, NULL, 1)",
        arrayOf<Any?>(id, type, title),
    )

    private fun count(table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`", emptyArray()).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private inline fun timeMs(block: () -> Unit): String {
        val start = System.nanoTime()
        block()
        return String.format(java.util.Locale.US, "%.2f", (System.nanoTime() - start) / 1_000_000.0)
    }

    private fun databaseBytes(): Long =
        db.query("PRAGMA page_count", emptyArray()).use { pages ->
            pages.moveToFirst()
            val pageCount = pages.getLong(0)
            db.query("PRAGMA page_size", emptyArray()).use { size ->
                size.moveToFirst()
                pageCount * size.getLong(0)
            }
        }

    /** A collaborator this test never calls; the snapshot path must not need it. */
    private fun unused(name: String): Any = Proxy.newProxyInstance(
        this::class.java.classLoader,
        arrayOf(TmdbApi::class.java, RatingsRepository::class.java),
    ) { proxy, method, _ ->
        when (method.name) {
            "equals" -> proxy === proxy
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "unused $name"
            else -> error("$name was called during a snapshot read: ${method.name}")
        }
    }

    private class FakeContentFilter : ContentFilterSettings {
        override val hideAdult: StateFlow<Boolean> = MutableStateFlow(false)

        override suspend fun setHideAdult(value: Boolean) {
            (hideAdult as MutableStateFlow).value = value
        }
    }

    private companion object {
        const val DB_NAME = "smart-list-freshness.db"

        /** The screen's first window, so the timed page read is the one a user waits for. */
        const val SMART_PAGE_SIZE = 200
    }
}
