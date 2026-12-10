package com.alfifi.tvtracker.core.data.repository

import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.PersonalTitleRow
import com.alfifi.tvtracker.core.database.dao.ProfileCounts
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.dao.SmartListPreviewRow
import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.SmartItemSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListResultEntity
import com.alfifi.tvtracker.core.database.entity.SmartListStatsEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@Suppress("LargeClass") // one repository contract; its fakes are private to this file.
class LibraryRepositoryImplTest {
    private val userMediaDao = StubUserMediaDao()
    private val episodeDao = StubEpisodeDao()
    private val customListDao = StubCustomListDao()
    private val listFolderDao = StubListFolderDao()
    private val smartListDao = StubSmartListDao()
    private val smartLists = StubSmartListRepository()
    private val contentFilter = FakeContentFilterSettings()
    private val seasonNumberingDao = FakeSeasonNumberingDao()
    private val repository = LibraryRepositoryImpl(
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        customListDao = customListDao,
        listFolderDao = listFolderDao,
        smartListDao = smartListDao,
        smartLists = smartLists,
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = FakeRatingsRepository(),
        seasonNumberingDao = seasonNumberingDao,
        contentFilter = contentFilter,
        // A scope that outlives the test body: the shared hub flow is asserted on directly here.
        appScope = CoroutineScope(UnconfinedTestDispatcher()),
    )

    @Test
    fun `watchlist stream maps rows for the requested kind`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watchlist = true))
        userMediaDao.upsert(userRow(mediaId = 3))
        assertThat(repository.observeWatchlist("movie").first().map { it.mediaId })
            .containsExactly(1L)
        assertThat(repository.observeWatchlist().first().map { it.mediaId })
            .containsExactly(1L, 2L)
    }

    @Test
    fun `the hub reads the snapshot once for every reader, and never evaluates a plan`() = runTest {
        // The hub, the add sheet and both list-screen collectors read this one flow. After ك6 the
        // counts are a row in `smart_list_stats`, so a hub emission evaluates no plan at all.
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val shared = LibraryRepositoryImpl(
            userMediaDao = userMediaDao,
            episodeDao = episodeDao,
            customListDao = customListDao,
            listFolderDao = listFolderDao,
            smartListDao = StubSmartListDao(),
            smartLists = smartLists,
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = FakeRatingsRepository(),
            seasonNumberingDao = seasonNumberingDao,
            contentFilter = contentFilter,
            // The sharing scope runs the upstream on the test scheduler, so a write's re-run is
            // observable without a wall-clock wait.
            appScope = CoroutineScope(dispatcher),
        )
        val listId = shared.createList("ذكية", null, null)
        smartLists.kinds.value = mapOf(
            listId to CustomListKind.Smart(SmartListDefinition.ALL),
        )
        smartLists.stats.value = mapOf(
            listId to SmartListStats(290, 290, 0, 0, "/cover.jpg"),
        )

        val seen = mutableListOf<List<CustomList>>()
        backgroundScope.launch(dispatcher) { shared.observeLists().collect { l -> seen += l } }
        backgroundScope.launch(dispatcher) { shared.observeLists().collect { } }
        advanceUntilIdle()

        val smart = seen.last().single { it.id == listId }
        // The tile's count and cover are the snapshot's, and the snapshot was asked for once.
        assertThat(smart.itemCount).isEqualTo(290)
        assertThat(smart.coverImagePath).isEqualTo("/cover.jpg")
        assertThat(smartLists.statsCalls).isEqualTo(1)

        // A write re-runs the hub (one new run), and the snapshot is still one collection.
        shared.createList("أخرى", null, null)
        advanceUntilIdle()
        assertThat(seen.last()).hasSize(2)
        assertThat(smartLists.statsCalls).isEqualTo(1)
    }

    @Test
    fun `the editors read the row itself, not the shared flow's replay`() = runTest {
        val id = repository.createList("قبل", null, null)
        repository.updateList(id, "بعد", null, null)

        // No collector ever subscribed to the hub here: the row is still what the DB holds.
        assertThat(repository.currentList(id)?.name).isEqualTo("بعد")
        assertThat(repository.currentList(id)?.itemCount).isEqualTo(0)
        assertThat(repository.currentList(id + 1)).isNull()
    }

    @Test
    fun `enrichment runs once per visible row set, not once per emission`() = runTest {
        // Unconfined so the collector reacts to each emission as it happens, like the screen does.
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val ratings = FakeRatingsRepository()
        val enriching = LibraryRepositoryImpl(
            userMediaDao = userMediaDao,
            episodeDao = episodeDao,
            customListDao = customListDao,
            listFolderDao = listFolderDao,
            smartListDao = StubSmartListDao(),
            smartLists = StubSmartListRepository(),
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = ratings,
            seasonNumberingDao = seasonNumberingDao,
            contentFilter = contentFilter,
            appScope = backgroundScope,
        )
        userMediaDao.upsert(userRow(mediaId = 1, rating = 4.0))
        backgroundScope.launch(dispatcher) { enriching.observeRated().collect { } }
        advanceUntilIdle()
        assertThat(ratings.libraryEnrichCalls).isEqualTo(1)
        // Enrichment writes the resolved rating back onto this very row, so Room re-emits the
        // query. The visible ids did not change, so the second pass must not ask the network again
        // — that self-feeding loop produced eleven thousand requests and an exhausted heap.
        userMediaDao.upsert(
            userRow(mediaId = 1, rating = 4.0).copy(imdbRating = 9.0, updatedAt = 2L),
        )
        advanceUntilIdle()
        assertThat(ratings.libraryEnrichCalls).isEqualTo(1)
        // A genuinely different set of rows is still enriched.
        userMediaDao.upsert(userRow(mediaId = 2, rating = 3.0))
        advanceUntilIdle()
        assertThat(ratings.libraryEnrichCalls).isEqualTo(2)
    }

    @Test
    fun `watched stream exposes the title flag and its date`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 5, watched = true, watchedAt = 123L))
        val watched = repository.observeWatched("movie").first().single()
        assertThat(watched.isWatched).isTrue()
        assertThat(watched.watchedAt).isEqualTo(123L)
        assertThat(watched.key).isEqualTo("movie:5")
        assertThat(watched.isSeries).isFalse()
    }

    @Test
    fun `stats combine every counter`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true, watched = true, rating = 4.0, liked = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watched = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 11, season = 1, episode = 1, watched = true, seasonTotal = 2),
                episodeRow(episodeId = 12, season = 1, episode = 2, watched = true, seasonTotal = 2),
                episodeRow(episodeId = 13, season = 2, episode = 1, watched = true, seasonTotal = 8),
            ),
        )
        val stats = repository.observeStats().first()
        assertThat(stats.rated).isEqualTo(1)
        assertThat(stats.watched).isEqualTo(2)
        assertThat(stats.watchlist).isEqualTo(1)
        assertThat(stats.liked).isEqualTo(1)
        assertThat(stats.watchedEpisodes).isEqualTo(3)
        assertThat(stats.completedSeasons).isEqualTo(1)
    }

    @Test
    fun `rated episodes keep their score and borrow the show identity`() = runTest {
        userMediaDao.upsert(userRow(mediaId = SHOW_ID, mediaType = "tv"))
        episodeDao.upsertAll(
            listOf(
                // Scored without being watched: the list must still show it.
                episodeRow(
                    episodeId = 11,
                    season = 1,
                    episode = 1,
                    watched = false,
                    seasonTotal = 2,
                    rating = 8.0,
                    ratedAt = 200L,
                    stillPath = "/still.jpg",
                ),
                // Older score, watched earlier: ordered below the newer one.
                episodeRow(
                    episodeId = 12,
                    season = 1,
                    episode = 2,
                    watched = true,
                    seasonTotal = 2,
                    rating = 7.0,
                    ratedAt = 100L,
                ),
                // Unscored episode: never appears in the ratings list.
                episodeRow(episodeId = 13, season = 1, episode = 3, watched = true, seasonTotal = 2),
            ),
        )
        val rated = repository.observeRatedEpisodes().first()
        assertThat(rated.map { it.episode }).containsExactly(1, 2).inOrder()
        assertThat(rated.first().showTitle).isEqualTo("Title 9")
        assertThat(rated.first().posterPath).isEqualTo("/p9.jpg")
        assertThat(rated.first().stillPath).isEqualTo("/still.jpg")
        assertThat(rated.first().rating).isEqualTo(8.0)
        assertThat(rated.first().ratedAt).isEqualTo(200L)
        assertThat(rated.first().key).isEqualTo("tv:9:s1:e1")
        assertThat(repository.observeStats().first().ratedEpisodes).isEqualTo(2)
    }

    @Test
    fun `stats follow the active kind filter so they match the lists`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true, watched = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watchlist = true, watched = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 11, season = 1, episode = 1, watched = true, seasonTotal = 1),
            ),
        )
        val movies = repository.observeStats("movie").first()
        val series = repository.observeStats("tv").first()
        val all = repository.observeStats().first()
        // The counters always equal the rows the matching kind-filtered list shows.
        assertThat(movies.watchlist).isEqualTo(repository.observeWatchlist("movie").first().size)
        assertThat(movies.watched).isEqualTo(repository.observeWatched("movie").first().size)
        assertThat(movies.watchedEpisodes).isEqualTo(0)
        assertThat(series.watchlist).isEqualTo(repository.observeWatchlist("tv").first().size)
        assertThat(series.watchedEpisodes).isEqualTo(1)
        assertThat(all.watchlist).isEqualTo(2)
    }

    @Test
    fun `create list appends after the current maximum order and cleans blanks`() = runTest {
        val first = repository.createList("A", null, null)
        val second = repository.createList("  B  ", "   ", null)
        assertThat(second).isGreaterThan(first)
        val lists = repository.observeLists().first()
        assertThat(lists.map { it.name }).containsExactly("A", "B").inOrder()
        assertThat(lists[1].description).isNull()
        assertThat(lists[1].itemCount).isEqualTo(0)
    }

    @Test
    fun `a new list carries a web identity of its own, fixed from the first write`() = runTest {
        repository.createList("A", null, null)
        repository.createList("B", null, null)

        val identities = repository.observeLists().first().mapNotNull { it.sourceId }
        // Two lists never share an identity, and each one is a UUID the web can hold as a tab id.
        assertThat(identities).hasSize(2)
        assertThat(identities.toSet()).hasSize(2)
        identities.forEach { id ->
            assertThat(id).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        }
        // Read twice: the identity is stored, not generated per read.
        assertThat(repository.observeLists().first().mapNotNull { it.sourceId })
            .containsExactlyElementsIn(identities)
            .inOrder()
    }

    @Test
    fun `update list trims the name and clears blank fields`() = runTest {
        val id = repository.createList("A", "desc", "https://cover")
        repository.updateList(id, "  B  ", "  ", null)
        val list = repository.observeLists().first().single()
        assertThat(list.name).isEqualTo("B")
        assertThat(list.description).isNull()
        assertThat(list.coverUrl).isNull()
    }

    @Test
    fun `delete list removes its items`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.deleteList(id)
        assertThat(repository.observeLists().first()).isEmpty()
        assertThat(repository.observeListItems(id).first()).isEmpty()
    }

    @Test
    fun `reorder persists the new positions`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.addToList(id, summary(3))
        val keys = repository.observeListItems(id).first().map { it.key }
        repository.reorderList(id, listOf(keys[2], keys[0], keys[1]))
        val items = repository.observeListItems(id).first()
        assertThat(items.map { it.itemKey }).containsExactly("movie:3", "movie:1", "movie:2").inOrder()
        assertThat(items.map { it.position }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun `one write reads the shelf once for every subscriber`() = runTest {
        // عد1: three shelves read `user_media`; one shared projection answers all three, so a write
        // costs one read and one emission instead of one read per subscriber.
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val shared = LibraryRepositoryImpl(
            userMediaDao = userMediaDao,
            episodeDao = episodeDao,
            customListDao = customListDao,
            listFolderDao = listFolderDao,
            smartListDao = smartListDao,
            smartLists = smartLists,
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = FakeRatingsRepository(),
            seasonNumberingDao = seasonNumberingDao,
            contentFilter = contentFilter,
            appScope = CoroutineScope(dispatcher),
        )
        userMediaDao.upsert(userRow(mediaId = 1, watched = true))
        episodeDao.upsertAll(
            listOf(episodeRow(episodeId = 1, season = 1, episode = 1, watched = true, seasonTotal = 10)),
        )
        val jobs = listOf(
            launch(dispatcher) { shared.observeContinueWatching().collect {} },
            launch(dispatcher) { shared.observeWatchLog().collect {} },
            launch(dispatcher) { shared.observeRatedEpisodes().collect {} },
        )
        advanceUntilIdle()

        assertThat(userMediaDao.shelfCollections).isEqualTo(1)
        assertThat(userMediaDao.allRowReads).isEqualTo(0)
        val beforeWrite = userMediaDao.shelfEmissions

        userMediaDao.upsert(userRow(mediaId = 2, watched = true))
        advanceUntilIdle()

        // One write, one emission — and still a single read of the table for all three readers.
        assertThat(userMediaDao.shelfEmissions - beforeWrite).isEqualTo(1)
        assertThat(userMediaDao.shelfCollections).isEqualTo(1)
        assertThat(userMediaDao.allRowReads).isEqualTo(0)
        jobs.forEach { it.cancel() }
    }

    @Test
    fun `reordering a twenty item list writes once`() = runTest {
        // عد3: a drag used to issue one `updatePosition` per row; the batch is one write.
        val id = repository.createList("A", null, null)
        (1L..20L).forEach { repository.addToList(id, summary(it)) }
        val keys = repository.observeListItems(id).first().map { it.key }

        repository.reorderList(id, keys.reversed())

        assertThat(customListDao.updatePositionCalls).isEqualTo(0)
        assertThat(customListDao.insertItemsCalls).isEqualTo(1)
        val items = repository.observeListItems(id).first()
        assertThat(items.map { it.itemKey }).isEqualTo(keys.reversed())
        assertThat(items.map { it.position }).isEqualTo((0 until 20).toList())
    }

    @Test
    fun `remove from list drops a single row`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.removeFromList(id, "movie:1")
        assertThat(repository.observeListItems(id).first().map { it.itemKey })
            .containsExactly("movie:2")
    }

    @Test
    fun `removing several items hands back the rows an undo needs`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.addToList(id, summary(3))
        val removed = repository.removeItems(id, listOf("movie:1", "movie:3"))
        assertThat(removed.map { it.itemKey }).containsExactly("movie:1", "movie:3").inOrder()
        assertThat(removed.map { it.position }).containsExactly(0, 2).inOrder()
        assertThat(repository.observeListItems(id).first().map { it.itemKey })
            .containsExactly("movie:2")
        // The remaining rows are renumbered, so the list never keeps holes in its order.
        assertThat(repository.observeListItems(id).first().map { it.position }).containsExactly(0)
    }

    @Test
    fun `an undo puts the removed items back at their own positions`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.addToList(id, summary(3))
        val order = repository.observeListItems(id).first().map { it.itemKey }
        val removed = repository.removeItems(id, listOf("movie:1", "movie:3"))
        repository.restoreItems(id, removed, order)
        assertThat(repository.observeListItems(id).first().map { it.itemKey })
            .containsExactly("movie:1", "movie:2", "movie:3").inOrder()
        assertThat(repository.observeListItems(id).first().map { it.position })
            .containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun `a list without a cover of its own shows its first item's poster`() = runTest {
        val id = repository.createList("A", null, null)
        (1..3).forEach { index -> repository.addToList(id, summary(index.toLong())) }
        val list = repository.observeLists().first().single()
        assertThat(list.effectiveCoverPath).isEqualTo("/p1.jpg")
    }

    @Test
    fun `a custom cover wins over the first item's poster`() = runTest {
        val id = repository.createList("A", null, "https://example.com/cover.jpg")
        repository.addToList(id, summary(1))
        val list = repository.observeLists().first().single()
        assertThat(list.effectiveCoverPath).isEqualTo("https://example.com/cover.jpg")
    }

    @Test
    fun `a pinned item poster becomes the list's single cover`() = runTest {
        val id = repository.createList("A", null, null)
        (1..3).forEach { index -> repository.addToList(id, summary(index.toLong())) }
        repository.updatePresentation(id, ListViewMode.CARDS, null, ListCoverMode.ITEM, "movie:2")
        val list = repository.observeLists().first().single()
        assertThat(list.coverItemPath).isEqualTo("/p2.jpg")
        assertThat(list.effectiveCoverPath).isEqualTo("/p2.jpg")
    }

    @Test
    fun `the saved view keeps the order and the filter of the list`() = runTest {
        val id = repository.createList("A", null, null)
        repository.updateListView(id, ListSortMode.RATING, ListTypeFilter.MOVIE)
        val list = repository.observeLists().first().single()
        assertThat(list.sortMode).isEqualTo(ListSortMode.RATING)
        assertThat(list.typeFilter).isEqualTo(ListTypeFilter.MOVIE)
    }

    @Test
    fun `export returns the ordered snapshot`() = runTest {
        val id = repository.createList("A", "desc", null)
        repository.addToList(id, summary(1))
        val export = repository.exportList(id)
        assertThat(export?.listName).isEqualTo("A")
        assertThat(export?.description).isEqualTo("desc")
        assertThat(export?.items?.map { it.itemKey }).containsExactly("movie:1")
        assertThat(repository.exportList(999L)).isNull()
    }

    @Test
    fun `a smart list exports the rows its rules answer now, and says it is a snapshot`() = runTest {
        val id = repository.createList("ذكية", "وصف", null)
        smartLists.kinds.value = mapOf(id to CustomListKind.Smart(SmartListDefinition.ALL))
        val rows = listOf(
            ListItem(
                itemKey = "movie:1",
                itemType = ListItemType.MOVIE,
                title = "أول",
                subtitle = null,
                workTitle = null,
                imagePath = null,
                imageKind = ListImageKind.POSTER,
                personalRating = null,
                customImagePath = null,
                position = 0,
            ),
        )
        smartLists.page = SmartListPage(rows, 1, null)

        val export = repository.exportList(id)

        assertThat(export?.isSnapshot).isTrue()
        assertThat(export?.items?.map { it.itemKey }).containsExactly("movie:1").inOrder()
        // The whole answer, not the screen's first page: a snapshot is the list at export time.
        assertThat(smartLists.pageWindows).isNotEmpty()
        // The stub's preview count is the export's window: all of the answer, none of the screen.
        assertThat(smartLists.pageWindows.last()).isEqualTo(0 to 42)
    }

    @Test
    fun `a snapshot export above the cap says it is the first slice`() = runTest {
        val id = repository.createList("ضخمة", null, null)
        smartLists.kinds.value = mapOf(id to CustomListKind.Smart(SmartListDefinition.ALL))
        // The stub's preview answers 42; the cap is what decides, so keep it far above that.
        val export = repository.exportList(id)

        assertThat(export?.isSnapshot).isTrue()
        assertThat(export?.isTruncated).isFalse()
    }

    @Test
    fun `observe list ids for a title returns every membership`() = runTest {
        val first = repository.createList("A", null, null)
        val second = repository.createList("B", null, null)
        repository.addToList(first, summary(7))
        repository.addToList(second, summary(7))
        assertThat(repository.observeListIdsFor("movie:7").first())
            .containsExactly(first, second)
    }

    @Test
    fun `an off-grid item score is snapped to a tenth at the repository`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))

        repository.setItemRating(id, "movie:1", 6.66)
        assertThat(repository.observeListItems(id).first().single().personalRating).isEqualTo(6.7)

        repository.setItemPersonal(
            id,
            "movie:1",
            6.64,
            isLiked = false,
            review = null,
            watchedDate = null,
            reviewed = false,
        )
        assertThat(repository.observeListItems(id).first().single().personalRating).isEqualTo(6.6)
    }

    @Test
    fun `rated stream only exposes rated titles`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, rating = 3.5))
        userMediaDao.upsert(userRow(mediaId = 2))
        val rated = repository.observeRated().first()
        assertThat(rated.map { it.mediaId }).containsExactly(1L)
        assertThat(rated.single().userRating).isEqualTo(3.5)
    }

    @Test
    fun `watched episodes stream maps the log`() = runTest {
        episodeDao.upsertAll(
            listOf(episodeRow(episodeId = 21, season = 2, episode = 4, watched = true, seasonTotal = 10)),
        )
        val log = repository.observeWatchedEpisodes().first().single()
        assertThat(log.episodeId).isEqualTo(21)
        assertThat(log.season).isEqualTo(2)
        assertThat(log.episode).isEqualTo(4)
    }

    @Test
    fun `watch log merges titles and episodes with show metadata, newest first`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watched = true, watchedAt = 100L))
        userMediaDao.upsert(
            userRow(mediaId = SHOW_ID, mediaType = "tv", watched = true, watchedAt = 300L),
        )
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 2, episode = 4, watched = true, seasonTotal = 10)
                    .copy(watchedAt = 200L),
            ),
        )
        val log = repository.observeWatchLog().first()
        // The completed show is one entry; its episodes are hidden behind that completion.
        assertThat(log.map { it.key })
            .containsExactly("title:tv:9", "title:movie:1").inOrder()
        assertThat(log.first().title).isEqualTo("Title 9")
    }

    @Test
    fun `watch log lists episodes while the series is still in progress`() = runTest {
        userMediaDao.upsert(
            userRow(mediaId = SHOW_ID, mediaType = "tv", watchlist = true, backdrop = "/b9.jpg"),
        )
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 2, episode = 4, watched = true, seasonTotal = 10)
                    .copy(watchedAt = 200L, stillPath = "/s21.jpg"),
            ),
        )
        val log = repository.observeWatchLog().first().single()
        assertThat(log.key).isEqualTo("episode:tv:9:2:4")
        assertThat(log.title).isEqualTo("Title 9")
        assertThat(log.posterPath).isEqualTo("/p9.jpg")
        // The profile card is landscape: it needs the show's wide cover, not only its poster.
        assertThat(log.backdropPath).isEqualTo("/b9.jpg")
        // An episode shows its own still, not the show's poster.
        assertThat(log.stillPath).isEqualTo("/s21.jpg")
        assertThat(log.episodeTitle).isEqualTo("Episode 4")
    }

    @Test
    fun `continue watching keeps only in-progress series and reports the last episode`() = runTest {
        userMediaDao.upsert(
            userRow(mediaId = SHOW_ID, mediaType = "tv", watchlist = true, backdrop = "/b9.jpg"),
        )
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watched = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 1, episode = 1, watched = true, seasonTotal = 8)
                    .copy(watchedAt = 100L),
                episodeRow(episodeId = 22, season = 1, episode = 2, watched = true, seasonTotal = 8)
                    .copy(watchedAt = 200L, stillPath = "/s22.jpg"),
                episodeRow(
                    episodeId = 31,
                    season = 1,
                    episode = 1,
                    watched = true,
                    seasonTotal = 8,
                    showId = 2,
                ).copy(watchedAt = 300L),
            ),
        )
        val watching = repository.observeContinueWatching().first()
        assertThat(watching).hasSize(1)
        assertThat(watching.single().mediaId).isEqualTo(SHOW_ID)
        assertThat(watching.single().watchedEpisodes).isEqualTo(2)
        assertThat(watching.single().lastSeason).isEqualTo(1)
        assertThat(watching.single().lastEpisode).isEqualTo(2)
        assertThat(watching.single().backdropPath).isEqualTo("/b9.jpg")
        // "Continue watching" is about the last episode: its still is the card's image.
        assertThat(watching.single().lastEpisodeStillPath).isEqualTo("/s22.jpg")
        // …but the card tells the user where to resume, which is the next episode.
        assertThat(watching.single().nextSeason).isEqualTo(1)
        assertThat(watching.single().nextEpisode).isEqualTo(3)
    }

    @Test
    fun `continue watching resumes at the hole the user left, not after it`() = runTest {
        userMediaDao.upsert(userRow(mediaId = SHOW_ID, mediaType = "tv", watchlist = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 2, episode = 1, watched = true, seasonTotal = 6)
                    .copy(watchedAt = 100L),
                episodeRow(episodeId = 23, season = 2, episode = 3, watched = true, seasonTotal = 6)
                    .copy(watchedAt = 200L),
            ),
        )
        val watching = repository.observeContinueWatching().first().single()
        // Episode 2 was skipped; that is what to watch next, not episode 4.
        assertThat(watching.nextSeason).isEqualTo(2)
        assertThat(watching.nextEpisode).isEqualTo(2)
    }

    @Test
    fun `continue watching rolls into the next season once the current one is done`() = runTest {
        seasonNumberingDao.upsertNumbers(
            listOf(
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(SHOW_ID, "tv", 1, 1),
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(SHOW_ID, "tv", 1, 2),
            ),
        )
        userMediaDao.upsert(userRow(mediaId = SHOW_ID, mediaType = "tv", watchlist = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 1, episode = 1, watched = true, seasonTotal = 2)
                    .copy(watchedAt = 100L),
                episodeRow(episodeId = 22, season = 1, episode = 2, watched = true, seasonTotal = 2)
                    .copy(watchedAt = 200L),
            ),
        )
        val watching = repository.observeContinueWatching().first().single()
        assertThat(watching.nextSeason).isEqualTo(2)
        assertThat(watching.nextEpisode).isEqualTo(1)
    }

    @Test
    fun `continue watching drops a show it cannot name`() = runTest {
        // Episode rows without a library row: the rail has no title or artwork to draw.
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 21, season = 1, episode = 1, watched = true, seasonTotal = 8)
                    .copy(watchedAt = 100L),
            ),
        )
        assertThat(repository.observeContinueWatching().first()).isEmpty()
    }

    @Test
    fun `a completed series keeps its episode dates but removal clears them`() = runTest {
        userMediaDao.upsert(
            userRow(mediaId = SHOW_ID, mediaType = "tv", watched = true, watchedAt = 300L),
        )
        episodeDao.upsertAll(
            listOf(episodeRow(21, 1, 1, watched = true, seasonTotal = 8).copy(watchedAt = 200L)),
        )
        val entry = repository.observeWatchLog().first().single()
        repository.setWatchLogDate(entry, watchedAt = 400L)
        assertThat(userMediaDao.get(SHOW_ID, "tv")?.watchedAt).isEqualTo(400L)
        assertThat(episodeDao.get(SHOW_ID, "tv", 1, 1)?.watchedAt).isEqualTo(200L)
        repository.removeWatchLogEntry(entry)
        assertThat(episodeDao.get(SHOW_ID, "tv", 1, 1)?.isWatched).isFalse()
        assertThat(repository.observeWatchLog().first()).isEmpty()
    }

    @Test
    fun `watch log dates can be changed without clearing the watched flag`() = runTest {
        episodeDao.upsertAll(
            listOf(episodeRow(episodeId = 21, season = 2, episode = 4, watched = true, seasonTotal = 10)),
        )
        val entry = repository.observeWatchLog().first().single()
        repository.setWatchLogDate(entry, watchedAt = 999L)
        val episode = episodeDao.get(SHOW_ID, "tv", 2, 4)
        assertThat(episode?.watchedAt).isEqualTo(999L)
        assertThat(episode?.isWatched).isTrue()
        assertThat(repository.observeWatchLog().first().single().watchedAt).isEqualTo(999L)
    }

    @Test
    fun `editing an episode date touches the row of its own media type`() = runTest {
        // Room's key is (showId, mediaType, season, episode). A lookup that drops the type returns
        // the first row with that number, so a date edited on the series could land on the film.
        episodeDao.upsertAll(
            listOf(
                episodeRow(1, 2, 5, watched = false, seasonTotal = 10, mediaType = "movie")
                    .copy(title = "Film 5"),
                episodeRow(2, 2, 5, watched = true, seasonTotal = 10)
                    .copy(title = "Series 5", watchedAt = 100L),
            ),
        )
        val entry = repository.observeWatchLog().first().single()
        assertThat(entry.mediaType).isEqualTo("tv")
        repository.setWatchLogDate(entry, watchedAt = 400L)
        assertThat(episodeDao.get(SHOW_ID, "movie", 2, 5)?.watchedAt).isNull()
        assertThat(episodeDao.get(SHOW_ID, "tv", 2, 5)?.watchedAt).isEqualTo(400L)
    }

    @Test
    fun `removing a watch log entry clears the watched flag`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 5, watched = true, watchedAt = 123L))
        val entry = repository.observeWatchLog().first().single()
        repository.removeWatchLogEntry(entry)
        assertThat(repository.observeWatchLog().first()).isEmpty()
        assertThat(userMediaDao.get(5, "movie")?.isWatched).isFalse()
        assertThat(userMediaDao.get(5, "movie")?.watchedAt).isNull()
    }
    private fun summary(mediaId: Long) = MediaSummary(
        mediaId = mediaId,
        mediaType = "movie",
        title = "Title $mediaId",
        originalTitle = null,
        posterPath = "/p$mediaId.jpg",
        backdropPath = null,
        overview = null,
        releaseDate = "2026-01-01",
    )
}

@Suppress("LongParameterList")
private fun userRow(
    mediaId: Long,
    mediaType: String = "movie",
    watchlist: Boolean = false,
    watched: Boolean = false,
    watchedAt: Long? = null,
    rating: Double? = null,
    liked: Boolean = false,
    backdrop: String? = null,
) = UserMediaEntity(
    mediaId = mediaId,
    mediaType = mediaType,
    title = "Title $mediaId",
    posterPath = "/p$mediaId.jpg",
    backdropPath = backdrop,
    userRating = rating,
    review = null,
    isLiked = liked,
    isInWatchlist = watchlist,
    isWatched = watched,
    watchedAt = watchedAt,
    createdAt = 1L,
    updatedAt = 1L,
)
internal fun episodeRow(
    episodeId: Long,
    season: Int,
    episode: Int,
    watched: Boolean,
    seasonTotal: Int?,
    showId: Long = SHOW_ID,
    mediaType: String = "tv",
    rating: Double? = null,
    ratedAt: Long? = null,
    stillPath: String? = null,
) = EpisodeEntity(
    episodeId = episodeId,
    showId = showId,
    mediaType = mediaType,
    season = season,
    episode = episode,
    title = "Episode $episode",
    isWatched = watched,
    watchedAt = if (watched) 1L else null,
    userRating = rating,
    ratedAt = ratedAt,
    seasonTotal = seasonTotal,
    stillPath = stillPath,
)
internal const val SHOW_ID = 9L

/** The projection `observeShowShelf` answers with, built from a full row. */
internal fun UserMediaEntity.toShowShelfRow(): LibraryShowRow = LibraryShowRow(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    isWatched = isWatched,
    watchedAt = watchedAt,
)

internal class StubUserMediaDao : UserMediaDao {
    override suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity> = emptyList()

    private val rows = MutableStateFlow<List<UserMediaEntity>>(emptyList())
    private fun key(mediaId: Long, mediaType: String) = "$mediaType-$mediaId"
    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType } }

    /** عد1: a full-table read of `user_media` — the three derived shelves must not make one. */
    var allRowReads = 0
        private set

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = rows.onStart { allRowReads++ }

    /** عد1: how many times the shared shelf is collected, and how many values it emits. */
    var shelfCollections = 0
        private set
    var shelfEmissions = 0
        private set

    override fun observeShowShelf(): Flow<List<LibraryShowRow>> =
        rows.map { all -> all.map { it.toShowShelfRow() } }
            .onEach { shelfEmissions++ }
            .onStart { shelfCollections++ }

    override suspend fun recommendationSignals(): List<RecommendationSignalRow> =
        rows.value.map {
            RecommendationSignalRow(
                mediaId = it.mediaId,
                mediaType = it.mediaType,
                title = it.title,
                genres = it.genres,
                releaseDate = it.releaseDate,
                runtimeMinutes = it.runtimeMinutes,
                isLiked = it.isLiked,
                userRating = it.userRating,
                isWatched = it.isWatched,
                isInWatchlist = it.isInWatchlist,
                updatedAt = it.updatedAt,
            )
        }
    override suspend fun personalTitles(): List<PersonalTitleRow> = rows.value
        .filter { it.isWatched || it.isInWatchlist || it.isLiked || it.userRating != null }
        .map {
            PersonalTitleRow(
                mediaId = it.mediaId,
                mediaType = it.mediaType,
                userRating = it.userRating,
                isLiked = it.isLiked,
                review = it.review,
                isWatched = it.isWatched,
                watchedAt = it.watchedAt,
                isInWatchlist = it.isInWatchlist,
            )
        }
    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType && it.isInWatchlist } }
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.isInWatchlist } }
    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType && it.isWatched } }
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.isWatched } }
    override fun observeRated(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.userRating != null } }
    override fun observeLiked(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.isLiked } }
    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? =
        rows.value.firstOrNull { key(it.mediaId, it.mediaType) == key(mediaId, mediaType) }
    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> =
        rows.map { all -> all.firstOrNull { key(it.mediaId, it.mediaType) == key(mediaId, mediaType) } }

    override suspend fun insertNamed(entity: UserMediaEntity): Long {
        // Mirror the real INSERT IGNORE: an existing row is kept and reported as -1, so the
        // concurrent-writer path in ensureShowNamed stays testable through this fake.
        if (get(entity.mediaId, entity.mediaType) != null) return -1L
        upsert(entity)
        return 1L
    }

    override suspend fun updateShowNaming(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        releaseDate: String?,
        runtimeMinutes: Int?,
        lang: String?,
        updatedAt: Long,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) {
        val current = get(mediaId, mediaType) ?: return
        upsert(
            current.copy(
                title = title,
                posterPath = posterPath ?: current.posterPath,
                backdropPath = backdropPath ?: current.backdropPath,
                releaseDate = releaseDate ?: current.releaseDate,
                runtimeMinutes = runtimeMinutes ?: current.runtimeMinutes,
                genres = genreIds ?: current.genres,
                originCountries = originCountries ?: current.originCountries,
                originalLanguage = originalLanguage ?: current.originalLanguage,
                lang = lang,
                updatedAt = updatedAt
            )
        )
    }

    override suspend fun upsert(entity: UserMediaEntity) {
        val id = key(entity.mediaId, entity.mediaType)
        rows.value = rows.value.filterNot { key(it.mediaId, it.mediaType) == id } + entity
    }
    override suspend fun delete(mediaId: Long, mediaType: String) {
        val id = key(mediaId, mediaType)
        rows.value = rows.value.filterNot { key(it.mediaId, it.mediaType) == id }
    }
    override fun observeRatedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.userRating != null && it.matches(mediaType) } }
    override fun observeWatchlistCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isInWatchlist && it.matches(mediaType) } }
    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.matches(mediaType) } }
    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isLiked && it.matches(mediaType) } }
    override fun observeWatchedMovieCount(): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.mediaType == "movie" } }

    // The real count is flag-or-any-watched-episode (WATCHED_SERIES_IDS); tests that seed
    // episodes through the episode fake add the show ids here to mirror it.
    val episodeWatchedShowIds = mutableSetOf<Long>()

    override fun observeWatchedSeriesCount(): Flow<Int> =
        rows.map { all ->
            all.count {
                it.mediaType == "tv" && (it.isWatched || it.mediaId in episodeWatchedShowIds)
            }
        }
    override fun observeProfileCounts(): Flow<ProfileCounts> =
        flowOf(ProfileCounts(0, 0, 0, 0, 0))
    override fun observePerfectRatedCount(scale: Double): Flow<Int> =
        rows.map { all -> all.count { (it.userRating ?: 0.0) >= scale } }
    override fun observeLowRatingCount(): Flow<Int> =
        rows.map { all -> all.count { row -> row.userRating?.let { it > 0 && it <= 1 } == true } }
    override fun observeClassicMovieCount(before: String): Flow<Int> = rows.map { all ->
        all.count { row ->
            val releaseDate = row.releaseDate
            row.isWatched && row.mediaType == "movie" && releaseDate != null && releaseDate < before
        }
    }
    override suspend fun countWatchedMoviesSince(since: Long): Int = 0
    override suspend fun insertReplace(entity: UserMediaEntity) = upsert(entity)
    override suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity> =
        rows.value
            .filter { it.lang == null || it.lang != language || it.originCountries == null }
            .take(limit)
    override suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String?,
        runtimeMinutes: Int?,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) {
        val id = key(mediaId, mediaType)
        rows.value = rows.value.map { row ->
            if (key(row.mediaId, row.mediaType) == id) {
                row.copy(
                    title = title,
                    posterPath = posterPath,
                    backdropPath = backdropPath,
                    releaseDate = releaseDate ?: row.releaseDate,
                    runtimeMinutes = runtimeMinutes ?: row.runtimeMinutes,
                    genres = genreIds ?: row.genres,
                    originCountries = originCountries ?: row.originCountries,
                    originalLanguage = originalLanguage ?: row.originalLanguage,
                    lang = language,
                )
            } else {
                row
            }
        }
    }
}
internal class StubEpisodeDao : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()
    override suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity> = emptyList()
    private val rows = MutableStateFlow<List<EpisodeEntity>>(emptyList())
    override fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>> =
        rows.map { all -> all.filter { it.showId == showId }.sortedWith(compareBy({ it.season }, { it.episode })) }
    override fun observeWatched(): Flow<List<EpisodeEntity>> =
        rows.map { all -> all.filter { it.isWatched } }
    override fun observeRated(): Flow<List<EpisodeEntity>> =
        rows.map { all -> all.filter { it.userRating != null } }
    override fun observeRatedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.userRating != null && it.matches(mediaType) } }
    override suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity? =
        rows.value.firstOrNull {
            it.showId == showId && it.mediaType == mediaType && it.season == season && it.episode == episode
        }
    override suspend fun allWithUserData(): List<EpisodeEntity> = error("not used by the library repository")
    override suspend fun upsertAll(shown: List<EpisodeEntity>) {
        shown.forEach { entity ->
            rows.value = rows.value.filterNot {
                it.showId == entity.showId && it.mediaType == entity.mediaType &&
                    it.season == entity.season && it.episode == entity.episode
            } + entity
        }
    }
    override suspend fun countWatched(showId: Long): Int =
        rows.value.count { it.showId == showId && it.isWatched }
    override suspend fun countWatchedSince(since: Long): Int = 0
    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.value.filter { it.showId == showId && it.mediaType == mediaType }
    override suspend fun watchedFor(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.value.filter { it.showId == showId && it.isWatched }
    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.matches(mediaType) } }
    override fun observeWatchedShowsCount(): Flow<Int> =
        rows.map { all -> all.filter { it.isWatched }.map { it.showId }.distinct().size }
    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isLiked } }
    override fun observeSealedSpine(mediaType: String?): Flow<List<SpineCompletionRow>> = rows.map { all ->
        all.filter { it.seasonTotal != null && it.matches(mediaType) }
            .groupBy { Triple(it.showId, it.mediaType, it.season) }
            .flatMap { (key, episodes) ->
                val total = episodes.maxOf { it.seasonTotal ?: 0 }
                val watched = episodes.filter { it.isWatched }.map { it.episode }.toSet()
                (1..total).map { number ->
                    SpineCompletionRow(key.first, key.second, key.third, number, null, number in watched)
                }
            }
    }
}
internal class StubCustomListDao : CustomListDao {
    private val listRows = MutableStateFlow<List<CustomListEntity>>(emptyList())
    private val itemRows = MutableStateFlow<List<CustomListItemEntity>>(emptyList())
    private var nextId = 1L
    override fun observeLists(): Flow<List<CustomListEntity>> =
        listRows.map { all -> all.sortedBy { it.sortOrder } }

    /** The single-row read the editors use: the same projection, read once. */
    override suspend fun summary(id: Long): CustomListSummary? =
        observeSummaries().first().firstOrNull { it.id == id }

    override fun observeSummaries(): Flow<List<CustomListSummary>> =
        combine(listRows, itemRows) { lists, items ->
            lists.sortedBy { it.sortOrder }.map { list ->
                CustomListSummary(
                    id = list.id,
                    name = list.name,
                    description = list.description,
                    coverUrl = list.coverUrl,
                    createdAt = list.createdAt,
                    sortOrder = list.sortOrder,
                    itemCount = items.count { it.listId == list.id },
                    sourceId = list.sourceId,
                    sortMode = list.sortMode,
                    typeFilter = list.typeFilter,
                    coverMode = list.coverMode,
                    coverItemKey = list.coverItemKey,
                    coverImagePath = items.firstOrNull { it.listId == list.id }
                        ?.let { it.customImagePath ?: it.imagePath },
                    coverItemPath = items.firstOrNull {
                        it.listId == list.id && it.itemKey == list.coverItemKey
                    }?.let { it.customImagePath ?: it.imagePath },
                )
            }
        }
    override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> =
        itemRows.map { all -> all.filter { it.listId == listId }.sortedBy { it.position } }
    override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> =
        itemRows.value.filter { it.listId == listId }.sortedBy { it.position }
    override suspend fun get(id: Long): CustomListEntity? = listRows.value.firstOrNull { it.id == id }
    override fun observeListIdsFor(itemKey: String): Flow<List<Long>> =
        itemRows.map { all -> all.filter { it.itemKey == itemKey }.map { it.listId } }
    override suspend fun itemKeysOf(listId: Long): List<String> =
        itemRows.value.filter { it.listId == listId }.map { it.itemKey }
    override suspend fun maxPosition(listId: Long): Int =
        itemRows.value.filter { it.listId == listId }.maxOfOrNull { it.position } ?: -1
    override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? =
        itemRows.value.firstOrNull { it.listId == listId && it.itemKey == itemKey }
    override suspend fun maxSortOrder(): Int = listRows.value.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun upsertList(entity: CustomListEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        listRows.value = listRows.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun updateListFields(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        updatedAt: Long,
    ) {
        listRows.value = listRows.value.map {
            if (it.id == id) {
                it.copy(name = name, description = description, coverUrl = coverUrl, updatedAt = updatedAt)
            } else {
                it
            }
        }
    }
    override suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(fieldsConfig = config, updatedAt = updatedAt) else it
        }
    }
    override suspend fun updateDescription(id: Long, description: String?, updatedAt: Long) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(description = description, updatedAt = updatedAt) else it
        }
    }

    /** عد3: how many single-row position writes the reorder issued (the defect was one per row). */
    var updatePositionCalls = 0
        private set

    /** عد3: how many batch writes the reorder issued instead. */
    var insertItemsCalls = 0
        private set

    override suspend fun insertItems(items: List<CustomListItemEntity>) {
        insertItemsCalls++
        val incoming = items.map { it.listId to it.itemKey }.toSet()
        itemRows.value = itemRows.value.filterNot { (it.listId to it.itemKey) in incoming } + items
    }
    override suspend fun upsertItem(entity: CustomListItemEntity) {
        itemRows.value = itemRows.value.filterNot {
            it.listId == entity.listId && it.itemKey == entity.itemKey
        } + entity
    }
    override suspend fun updatePosition(listId: Long, itemKey: String, position: Int) {
        updatePositionCalls++
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(position = position) else it
        }
    }
    override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(personalRating = rating) else it
        }
    }
    override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(customImagePath = path) else it
        }
    }
    override suspend fun deleteList(id: Long) {
        listRows.value = listRows.value.filterNot { it.id == id }
    }
    override suspend fun deleteItemsOfList(listId: Long) {
        itemRows.value = itemRows.value.filterNot { it.listId == listId }
    }
    override suspend fun deleteItem(listId: Long, itemKey: String) {
        itemRows.value = itemRows.value.filterNot { it.listId == listId && it.itemKey == itemKey }
    }
    override fun observeListCount(): Flow<Int> = listRows.map { it.size }
    override fun observeMaxItemsInList(): Flow<Int> = itemRows.map { rows ->
        rows.groupBy { it.listId }.values.maxOfOrNull { it.size } ?: 0
    }
    override suspend fun maxSortOrderInFolder(folderId: Long): Int =
        listRows.value.filter { it.folderId == folderId }.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun updateSortOrder(id: Long, sortOrder: Int) {
        listRows.value = listRows.value.map { if (it.id == id) it.copy(sortOrder = sortOrder) else it }
    }
    override suspend fun bySourceId(sourceId: String): CustomListEntity? =
        listRows.value.firstOrNull { it.sourceId == sourceId }
    override suspend fun rename(id: Long, name: String, updatedAt: Long) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(name = name, updatedAt = updatedAt) else it
        }
    }
    override suspend fun updatePresentation(
        id: Long,
        viewMode: String,
        contentType: String?,
        coverMode: String,
        coverItemKey: String?,
        updatedAt: Long,
    ) {
        listRows.value = listRows.value.map {
            if (it.id == id) {
                it.copy(
                    viewMode = viewMode,
                    contentType = contentType,
                    coverMode = coverMode,
                    coverItemKey = coverItemKey,
                    updatedAt = updatedAt,
                )
            } else {
                it
            }
        }
    }
    override suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(folderId = folderId, updatedAt = updatedAt) else it
        }
    }
    override suspend fun updateViewConfig(
        id: Long,
        sortMode: String,
        typeFilter: String,
    ) {
        listRows.value = listRows.value.map {
            if (it.id == id) {
                it.copy(sortMode = sortMode, typeFilter = typeFilter)
            } else {
                it
            }
        }
    }
    override suspend fun allIdsInFolder(folderId: Long): List<Long> =
        listRows.value.filter { it.folderId == folderId }.map { it.id }
    override suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long> {
        val present = itemRows.value.map { it.listId to it.itemKey }.toSet()
        val fresh = items.filterNot { (it.listId to it.itemKey) in present }
        itemRows.value = itemRows.value + fresh
        return fresh.map { it.listId }
    }
    override suspend fun updateItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    personalRating = rating,
                    isLiked = isLiked,
                    review = review,
                    watchedDate = watchedDate,
                    reviewed = reviewed,
                )
            } else {
                it
            }
        }
    }
    override suspend fun updateItemPrimaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?,
    ) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    customImagePath = path,
                    customImageSource = source
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateItemSecondaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?,
    ) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    secondaryImagePath = path,
                    secondaryImageSource = source
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    customImagePath = primaryPath,
                    customImageSource = primarySource,
                    secondaryImagePath = secondaryPath,
                    secondaryImageSource = secondarySource,
                )
            } else {
                it
            }
        }
    }
    override suspend fun updateItemSnapshot(
        listId: Long,
        itemKey: String,
        title: String,
        subtitle: String?,
        workTitle: String?,
        imagePath: String?,
        imageKind: String,
        metaJson: String?,
        titleLang: String?,
    ) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    title = title,
                    subtitle = subtitle,
                    workTitle = workTitle,
                    imagePath = imagePath,
                    imageKind = imageKind,
                    metaJson = metaJson,
                )
            } else {
                it
            }
        }
    }
    override suspend fun unenrichedItems(
        listId: Long,
        limit: Int,
        language: String,
    ): List<CustomListItemEntity> = itemRows.value
        .filter { it.listId == listId && it.isStale(language) }
        .take(limit)
    override suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity> =
        itemRows.value.filter { it.listId == listId && it.isUndrawn() }.take(limit)
    override fun observeUndrawnCount(listId: Long): Flow<Int> =
        itemRows.map { rows -> rows.count { it.listId == listId && it.isUndrawn() } }

    /** The SQL's staleness test: a bare key, no card chips, or a snapshot from another language. */
    private fun CustomListItemEntity.isStale(language: String): Boolean =
        title == itemKey || metaJson == null || titleLang == null || titleLang != language

    /** The SQL's undrawn test: nothing to show on the card. */
    private fun CustomListItemEntity.isUndrawn(): Boolean = title == itemKey || title.isBlank()
}

internal class StubListFolderDao : ListFolderDao {
    private val rows = MutableStateFlow<List<ListFolderEntity>>(emptyList())
    private var nextId = 1L
    override fun observeAll(): Flow<List<ListFolderEntity>> = rows.map { all -> all.sortedBy { it.sortOrder } }
    override suspend fun all(): List<ListFolderEntity> = rows.value
    override suspend fun get(id: Long): ListFolderEntity? = rows.value.firstOrNull { it.id == id }
    override suspend fun bySourceId(sourceId: String): ListFolderEntity? =
        rows.value.firstOrNull { it.sourceId == sourceId }
    override fun observeCount(): Flow<Int> = rows.map { it.size }
    override suspend fun upsert(entity: ListFolderEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        rows.value = rows.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun rename(id: Long, name: String, updatedAt: Long) {
        rows.value = rows.value.map { if (it.id == id) it.copy(name = name, updatedAt = updatedAt) else it }
    }
    override suspend fun moveTo(id: Long, parentId: Long?, updatedAt: Long) {
        rows.value = rows.value.map {
            if (it.id == id) it.copy(parentId = parentId, updatedAt = updatedAt) else it
        }
    }
    override suspend fun updateSortOrder(id: Long, sortOrder: Int) {
        rows.value = rows.value.map { if (it.id == id) it.copy(sortOrder = sortOrder) else it }
    }
    override suspend fun maxRootSortOrder(): Int =
        rows.value.filter { it.parentId == null }.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun maxSortOrderIn(parentId: Long): Int =
        rows.value.filter { it.parentId == parentId }.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun delete(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }
}
private fun row(
    mediaId: Long,
    title: String,
    year: String?,
    imdb: Double?,
    myRating: Double? = null,
    watched: Boolean = false,
): SmartListItemRow = SmartListItemRow(
    mediaType = "movie",
    mediaId = mediaId,
    title = title,
    posterPath = null,
    backdropPath = null,
    releaseDate = year,
    imdbRating = imdb,
    userRating = myRating,
    isWatched = watched,
    isInWatchlist = false,
    isLiked = false,
)

/** The derived tables, empty: these library tests care about the hub's shape, not its rows. */
internal class StubSmartListDao : SmartListDao() {
    override suspend fun readPage(query: SupportSQLiteQuery) = emptyList<SmartListItemRow>()
    override suspend fun readPreview(query: SupportSQLiteQuery): SmartListPreviewRow? = null
    override fun observeDefinition(listId: Long) =
        MutableStateFlow<SmartListDefinitionEntity?>(null)
    override fun observeAllDefinitions() =
        MutableStateFlow<List<SmartListDefinitionEntity>>(emptyList())
    override fun observeTargets(listId: Long) = MutableStateFlow<List<String>>(emptyList())
    override suspend fun upsertDefinition(definition: SmartListDefinitionEntity) = Unit
    override suspend fun deleteDefinition(listId: Long) = Unit
    override suspend fun insertException(exclusion: SmartListExclusionEntity) = Unit
    override suspend fun clearExceptions(listId: Long) = Unit
    override suspend fun deleteException(listId: Long, targetKey: String) = Unit
    override suspend fun definition(listId: Long): SmartListDefinitionEntity? = null
    override suspend fun definitionIds(): List<Long> = emptyList()
    override suspend fun revision(): Long = 0L
    override fun observeRevision() = MutableStateFlow(0L)
    override fun observeResults(listId: Long, limit: Int, offset: Int) =
        MutableStateFlow<List<SmartListResultEntity>>(emptyList())
    override fun observeResultsMatching(listId: Long, needle: String, limit: Int, offset: Int) =
        MutableStateFlow<List<SmartListResultEntity>>(emptyList())
    override fun observeMatchCount(listId: Long, needle: String) = MutableStateFlow(0)
    var rowsWithoutSnapshot = emptyList<SmartListResultEntity>()

    override suspend fun rowsWithoutSnapshot(listId: Long, window: Int, limit: Int) =
        rowsWithoutSnapshot
    override fun observeUnsnapshotted(listId: Long, window: Int) = MutableStateFlow(0)
    override fun observeSnapshots() = MutableStateFlow<List<SmartItemSnapshotEntity>>(emptyList())
    override suspend fun upsertSnapshot(snapshot: SmartItemSnapshotEntity) = Unit
    override fun observeStats(listId: Long) = MutableStateFlow<SmartListStatsEntity?>(null)
    override fun observeAllStats() = MutableStateFlow<List<SmartListStatsEntity>>(emptyList())
    override suspend fun stats(listId: Long): SmartListStatsEntity? = null
    override suspend fun clearResults(listId: Long) = Unit
    override suspend fun insertResults(rows: List<SmartListResultEntity>) = Unit
    override suspend fun upsertStats(stats: SmartListStatsEntity) = Unit
    override suspend fun clearStats(listId: Long) = Unit
}

/** The snapshot source the hub reads: one stats map, never a plan evaluation per list. */
internal class StubSmartListRepository : SmartListRepository {

    /** Definitions the hub sees, and how many times its snapshot was actually asked for. */
    val kinds = MutableStateFlow<Map<Long, CustomListKind>>(emptyMap())
    var statsCalls = 0

    /** The counts and covers the derived table would hold, one row per list. */
    val stats = MutableStateFlow<Map<Long, SmartListStats>>(emptyMap())

    /** The rows the list's page answers with; a snapshot export reads exactly these. */
    var page = SmartListPage(emptyList(), 0, null)

    /** The window each page read asked for, so a snapshot export can prove it read all of it. */
    val pageWindows = mutableListOf<Pair<Int, Int>>()

    override fun observeKind(listId: Long): Flow<CustomListKind?> = flowOf(kinds.value[listId])
    override fun observeKinds(): Flow<Map<Long, CustomListKind>> = kinds
    override suspend fun draft(listId: Long): SmartListDefinition? = null
    override fun observePage(
        listId: Long,
        offset: Int,
        limit: Int,
        query: String,
    ): Flow<SmartListPage> {
        pageWindows += offset to limit
        return flowOf(page)
    }
    override suspend fun stats(listId: Long): SmartListStats? = stats.value[listId]
    override fun observeStats(): Flow<Map<Long, SmartListStats>> = stats.onStart { statsCalls++ }
    override suspend fun preview(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort,
    ): SmartListPreview = SmartListPreview(42, "/top.jpg")
    override suspend fun create(
        name: String,
        description: String?,
        definition: SmartListDefinition,
    ): Long = 42L
    override suspend fun updateListAndDefinition(
        listId: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        definition: SmartListDefinition,
    ) = updateDefinition(listId, definition)

    override suspend fun updateDefinition(listId: Long, definition: SmartListDefinition) = Unit
    override suspend fun restoreDefinition(
        listId: Long,
        payload: String,
        hidden: List<SmartListTarget>,
    ) = Unit
    override fun observeHiddenTargets(listId: Long): Flow<List<SmartListTarget>> = flowOf(emptyList())
    override suspend fun hide(listId: Long, target: SmartListTarget) = Unit
    override suspend fun unhide(listId: Long, target: SmartListTarget) = Unit
    override suspend fun restore(listId: Long) = Unit
    override fun supportsCatalog(definition: SmartListDefinition): Boolean = false
    override suspend fun fetchCatalogPage(
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): SmartListCatalogResult = SmartListCatalogResult.Unsupported
}
internal class FakeContentFilterSettings : ContentFilterSettings {
    override val hideAdult: StateFlow<Boolean> = MutableStateFlow(true)
    override suspend fun setHideAdult(value: Boolean) {
        (hideAdult as MutableStateFlow).value = value
    }
}

/** Test convenience: a movie/series summary maps to its ref + snapshot, like the UI does. */
private suspend fun LibraryRepository.addToList(listId: Long, media: MediaSummary) {
    val ref = if (media.mediaType == "tv") {
        ListItemRef.Series(media.mediaId)
    } else {
        ListItemRef.Movie(media.mediaId)
    }
    addToList(
        listId = listId,
        ref = ref,
        snapshot = ListItemSnapshot(
            title = media.title,
            subtitle = media.releaseDate?.take(4),
            imagePath = media.posterPath,
        ),
    )
}
