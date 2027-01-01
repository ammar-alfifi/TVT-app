package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
// One screen's states, each a few lines: splitting it would duplicate the fake wiring four times.
@Suppress("LargeClass")
class CustomListDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()
    private val enrichment = FakeListEnrichmentRepository()
    private val smartLists = FakeSmartListRepository()

    private val details = FakeDetailsRepository()

    private fun viewModel(
        backups: FakeCloudBackupRepository = FakeCloudBackupRepository(),
    ): CustomListDetailViewModel {
        val viewModel = CustomListDetailViewModel(
            repository,
            smartLists,
            enrichment,
            details,
            FakeContext(),
            backups,
        )
        viewModel.load(LIST_ID)
        return viewModel
    }

    @Test
    fun `load observes the list and its items`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 2))
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )

        val state = viewModel().uiState.value

        assertThat(state.list?.name).isEqualTo("A")
        assertThat(state.items.map { it.itemKey }).containsExactly("movie:1", "movie:2").inOrder()
        assertThat(state.loading).isFalse()
    }

    @Test
    fun `a sort change reaches the screen without a rules change`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A"))
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(2, position = 0, title = "Zebra"),
                libraryItem(1, position = 1, title = "Alpha"),
            ),
        )
        val model = viewModel()
        assertThat(model.uiState.value.visibleItems.map { it.itemKey })
            .containsExactly("movie:2", "movie:1").inOrder()

        model.onSortModeChange(ListSortMode.NAME)
        advanceUntilIdle()

        assertThat(model.uiState.value.list?.sortMode).isEqualTo(ListSortMode.NAME)
        assertThat(model.uiState.value.visibleItems.map { it.itemKey })
            .containsExactly("movie:1", "movie:2").inOrder()
    }

    @Test
    fun `hiding a work names the list and the work, and unhide restores it`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            smartLists.targets.value = listOf(
                SmartListHiddenTarget(SmartListTarget.Work("movie", 1)),
                SmartListHiddenTarget(SmartListTarget.Work("tv", 2)),
            )
            val model = viewModel()

            val state = model.uiState.value
            assertThat(state.smartDefinition).isNotNull()
            assertThat(state.hiddenCount).isEqualTo(2)

            model.onHideItem(state.items.single())
            model.onRestoreEveryTarget()

            assertThat(smartLists.hidden).containsExactly(LIST_ID to SmartListTarget.Work("movie", 941))
            assertThat(smartLists.hiddenSnapshots).containsExactly(
                LIST_ID to SmartListHiddenTarget(
                    target = SmartListTarget.Work("movie", 941),
                    title = "Title 941",
                    imagePath = "/p941.jpg",
                ),
            )
            assertThat(smartLists.restoreCalls).isEqualTo(1)
        }

    @Test
    fun `a personal edit on a smart row writes this list's own row first`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            val model = viewModel()
            val item = model.uiState.value.items.single()

            model.onToggleLike(item)

            // Materialised first: every personal writer is an UPDATE keyed by (listId, itemKey) and
            // would otherwise change nothing, silently, leaving the card on its old value.
            assertThat(repository.added).containsExactly(LIST_ID to item.itemKey)
            assertThat(repository.personalWrites).hasSize(1)
            assertThat(repository.personalWrites.single().isLiked).isTrue()
            assertThat(repository.personalWrites.single().itemKey).isEqualTo(item.itemKey)
        }

    @Test
    fun `a smart row's rating is saved and its rule-owning actions stay blocked`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            val model = viewModel()
            val item = model.uiState.value.items.single()

            model.onSetItemRating(item, 8.0)
            model.onRemove(item)
            model.onMove(0, 0)
            model.onToggleReorderMode()

            assertThat(repository.itemRatings).hasSize(1)
            assertThat(repository.removed).isEmpty()
            assertThat(repository.reordered).isEmpty()
            assertThat(model.uiState.value.reorderMode).isFalse()
        }

    @Test
    fun `hiding the picked works of a smart list hides every one of them`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(
                listOf(libraryItem(941, position = 0), libraryItem(942, position = 1)),
                2,
                null,
            )
            val model = viewModel()
            val items = model.uiState.value.items

            model.onStartSelection()
            items.forEach(model::onToggleSelection)
            model.onDeleteSelected()

            assertThat(smartLists.hidden).containsExactly(
                LIST_ID to SmartListTarget.Work("movie", 941),
                LIST_ID to SmartListTarget.Work("movie", 942),
            )
            // Nothing is deleted: the rules own membership.
            assertThat(repository.removed).isEmpty()
            assertThat(model.uiState.value.selectionMode).isFalse()
        }

    @Test
    fun `a plain list never materialises a row for a like`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val model = viewModel()

        model.onToggleLike(model.uiState.value.items.single())

        assertThat(repository.added).isEmpty()
        assertThat(repository.personalWrites).hasSize(1)
    }

    @Test
    fun `hiding a row offers an undo that brings exactly that row back`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(
                listOf(libraryItem(941, position = 0), libraryItem(942, position = 1)),
                2,
                null,
            )
            val model = viewModel()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { model.writeEvents.toList(events) }
            val item = model.uiState.value.items.first()

            model.onHideItem(item)
            model.onUndoHide()

            assertThat(smartLists.hidden).containsExactly(LIST_ID to SmartListTarget.Work("movie", 941))
            assertThat(smartLists.unhidden).containsExactly(LIST_ID to SmartListTarget.Work("movie", 941))
            assertThat(events).containsExactly(
                CustomListWriteEvent.Hidden(listOf(SmartListTarget.Work("movie", 941))),
            )
            collector.cancel()
        }

    @Test
    fun `one hidden episode comes back without touching its show or its siblings`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            val episode = SmartListTarget.Episode("tv", 1396, 1, 2)
            smartLists.targets.value = listOf(
                SmartListHiddenTarget(SmartListTarget.Work("tv", 1396)),
                SmartListHiddenTarget(episode),
            )
            val model = viewModel()

            model.onRestoreTarget(episode)

            // The exception identity is the full episode key: the show and its siblings stay hidden.
            assertThat(smartLists.unhidden).containsExactly(LIST_ID to episode)
            assertThat(smartLists.restoreCalls).isEqualTo(0)
        }

    @Test
    fun `a failed hide never offers an undo`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
        smartLists.failHide = true
        val model = viewModel()
        val events = mutableListOf<CustomListWriteEvent>()
        val collector = launch(testDispatcher) { model.writeEvents.toList(events) }

        model.onHideItem(model.uiState.value.items.single())

        assertThat(events).isEmpty()
        assertThat(model.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        collector.cancel()
    }

    @Test
    fun `a wide smart list reads a wider window instead of an offset`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        // Above the whole-list limit, so the window still grows page by page (ع5).
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 12_000, null)
        val model = viewModel()

        val first = model.uiState.value
        assertThat(first.totalCount).isEqualTo(12_000)
        assertThat(first.canLoadMore).isTrue()
        assertThat(first.items).hasSize(1)

        model.onLoadMore()
        advanceUntilIdle()

        val second = model.uiState.value
        assertThat(second.pageLimit).isEqualTo(2 * SMART_PAGE_SIZE)
        assertThat(second.totalCount).isEqualTo(12_000)
        // Every read starts at zero and only widens: the order is total, so no row can repeat.
        // The header's one-row show probe is not a window; the rows are read from offset zero.
        val windows = smartLists.pageRequests.filterNot { it.second == 1 }
        assertThat(windows.map { it.first }.toSet()).containsExactly(0)
        assertThat(windows.map { it.second })
            .containsExactly(SMART_PAGE_SIZE, 2 * SMART_PAGE_SIZE)
            .inOrder()
    }

    @Test
    fun `a list that matches everything it returns has nothing more to load`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            val model = viewModel()

            assertThat(model.uiState.value.canLoadMore).isFalse()
            model.onLoadMore()
            advanceUntilIdle()

            // A plain «load more» on a finished list must not widen anything.
            assertThat(model.uiState.value.pageLimit).isEqualTo(2 * SMART_PAGE_SIZE)
            assertThat(model.uiState.value.canLoadMore).isFalse()
        }

    @Test
    fun `a fetchable smart list asks the catalog once when it opens`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
        smartLists.catalogResult = SmartListCatalogResult.Stored(added = 5, endReached = false)
        val model = viewModel()

        assertThat(smartLists.catalogFetches).hasSize(1)
        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.IDLE)

        // «تحميل المزيد» is the request for the next page, not a second automatic fetch.
        model.onLoadMore()
        advanceUntilIdle()
        assertThat(smartLists.catalogFetches).hasSize(2)
    }

    @Test
    fun `a catalog page that added rows keeps the count provisional until the refreshed rows land`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            smartLists.catalogResult = SmartListCatalogResult.Stored(added = 5, endReached = false)
            val model = viewModel()
            advanceUntilIdle()

            val pending = model.uiState.value
            assertThat(pending.catalogState).isEqualTo(CatalogState.IDLE)
            assertThat(pending.catalogCountCalculating).isTrue()

            smartLists.page.value = SmartListPage(
                listOf(libraryItem(941, position = 0), libraryItem(942, position = 1)),
                totalCount = 2,
                coverPath = null,
            )
            advanceUntilIdle()

            val settled = model.uiState.value
            assertThat(settled.catalogCountCalculating).isFalse()
            assertThat(settled.totalCount).isEqualTo(2)
        }

    @Test
    fun `a list of 450 results is read whole, with no load-more button`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "قراءة كاملة").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
            ),
        )
        val rows = (0 until 450).map { libraryItem(it.toLong(), position = it) }
        smartLists.page.value = SmartListPage(rows, totalCount = 450, coverPath = null)
        // The fake answers with the whole list whatever the window is; the test is about the ask.
        val model = viewModel()
        advanceUntilIdle()

        // The first read is the window; the state then asks for all of it (ع5).
        val windows = smartLists.pageRequests.filterNot { it.second == 1 }
        assertThat(windows.first()).isEqualTo(0 to SMART_PAGE_SIZE)
        assertThat(windows.last()).isEqualTo(0 to 450)
        assertThat(model.uiState.value.canLoadMore).isFalse()
        assertThat(model.uiState.value.totalCount).isEqualTo(450)
    }

    @Test
    fun `a list above the whole-list limit keeps its window and the button`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ضخمة").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
            ),
        )
        val rows = (0 until SMART_PAGE_SIZE).map { libraryItem(it.toLong(), position = it) }
        smartLists.page.value = SmartListPage(rows, totalCount = 12_000, coverPath = null)
        val model = viewModel()
        advanceUntilIdle()

        assertThat(smartLists.pageRequests.filterNot { it.second == 1 }.toSet())
            .containsExactly(0 to SMART_PAGE_SIZE)
        assertThat(model.uiState.value.canLoadMore).isTrue()
        // «تحميل المزيد» widens the window; the total stays the true one.
        model.onLoadMore()
        advanceUntilIdle()
        assertThat(smartLists.pageRequests.filterNot { it.second == 1 }.last())
            .isEqualTo(0 to 2 * SMART_PAGE_SIZE)
        assertThat(model.uiState.value.totalCount).isEqualTo(12_000)
    }

    @Test
    fun `a short list can ask the catalog for more without widening its local window`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "قصيرة").copy(
                    kind = CustomListKind.Smart(SmartListDefinition.ALL),
                ),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            smartLists.catalogResult = SmartListCatalogResult.Stored(added = 5, endReached = false)
            val model = viewModel()
            val windowsBefore = smartLists.pageRequests.toList()

            model.onLoadMoreFromCatalog()
            advanceUntilIdle()

            assertThat(smartLists.catalogFetches).hasSize(2)
            assertThat(smartLists.pageRequests).isEqualTo(windowsBefore)
            assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.IDLE)
        }

    @Test
    fun `a failed catalog fetch can be retried from a short list`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(emptyList(), 0, null)
        smartLists.catalogResult = SmartListCatalogResult.Failed
        val model = viewModel()

        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.FAILED)

        smartLists.catalogResult = SmartListCatalogResult.Stored(added = 3, endReached = false)
        model.onLoadMoreFromCatalog()
        advanceUntilIdle()

        assertThat(smartLists.catalogFetches).hasSize(2)
        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.IDLE)
    }

    @Test
    fun `a full window that cannot be fetched still reports unsupported`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "شخصية").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
            ),
        )
        smartLists.page.value = SmartListPage(
            (0 until SMART_PAGE_SIZE).map { libraryItem(it.toLong(), position = it) },
            totalCount = 450,
            coverPath = null,
        )
        smartLists.catalogsSupported = false
        val model = viewModel()
        advanceUntilIdle()

        assertThat(smartLists.catalogFetches).isEmpty()
        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.UNSUPPORTED)
    }

    @Test
    fun `an empty episode list still names its chosen show from the library`() = runTest(testDispatcher) {
        val definition = SmartListDefinition(
            scope = com.alfifi.tvtracker.core.domain.model.SmartListScope.EPISODES,
            conditions = com.alfifi.tvtracker.core.domain.model.SmartListConditions(showId = SHOW_ID),
        )
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "حلقات").copy(kind = CustomListKind.Smart(definition)),
        )
        smartLists.kinds.value = mapOf(LIST_ID to CustomListKind.Smart(definition))
        repository.entries.value = listOf(
            com.alfifi.tvtracker.core.domain.model.LibraryEntry(
                mediaId = SHOW_ID,
                mediaType = "tv",
                title = "مسلسل الاختبار",
                posterPath = null,
                backdropPath = null,
                userRating = null,
                review = null,
                isLiked = false,
                isInWatchlist = false,
                isWatched = false,
                watchedAt = null,
                updatedAt = 0,
            ),
        )
        smartLists.page.value = SmartListPage(emptyList(), 0, null)

        val model = viewModel()
        advanceUntilIdle()

        assertThat(model.uiState.value.showTitle).isEqualTo("مسلسل الاختبار")
    }

    @Test
    fun `a list that already fills the window fetches nothing on open`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ممتلئة").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
            ),
        )
        // 450 matches, one page on screen: the local window is the whole request (D-F).
        smartLists.page.value = SmartListPage(
            (0 until SMART_PAGE_SIZE).map { libraryItem(it.toLong(), position = it) },
            totalCount = 450,
            coverPath = null,
        )

        val model = viewModel()
        advanceUntilIdle()

        assertThat(model.uiState.value.totalCount).isEqualTo(450)
        assertThat(smartLists.catalogFetches).isEmpty()
        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.IDLE)

        // Opening it again changes nothing either — the catalog does not grow with every visit.
        viewModel()
        advanceUntilIdle()
        assertThat(smartLists.catalogFetches).isEmpty()
    }

    @Test
    fun `a short list asks for exactly one page`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "قصيرة").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
            ),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(7, position = 0)), 1, null)

        viewModel()
        advanceUntilIdle()

        assertThat(smartLists.catalogFetches).hasSize(1)
    }

    @Test
    fun `the fetch asks tmdb for the list's own order`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "بالسنة").copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
                sortMode = ListSortMode.YEAR,
            ),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)

        viewModel().onLoadMore()
        advanceUntilIdle()

        // (D-G): the page fetched is the page the order draws.
        assertThat(smartLists.catalogSorts.toSet()).containsExactly(SmartListSort.YEAR)
    }

    @Test
    fun `a list that cannot be fetched never asks the catalog`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
        smartLists.catalogsSupported = false
        val model = viewModel()

        model.onLoadMore()
        advanceUntilIdle()

        assertThat(smartLists.catalogFetches).isEmpty()
        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.UNSUPPORTED)
    }

    @Test
    fun `a failed fetch keeps the local rows and says so without an error screen`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(
                customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
            )
            smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
            smartLists.catalogResult = SmartListCatalogResult.Failed
            val model = viewModel()

            val state = model.uiState.value
            assertThat(state.catalogState).isEqualTo(CatalogState.FAILED)
            assertThat(state.loadError).isFalse()
            assertThat(state.items.map { it.itemKey }).containsExactly("movie:941")
        }

    @Test
    fun `a finished catalog ends the definition`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(941, position = 0)), 1, null)
        smartLists.catalogResult = SmartListCatalogResult.Stored(added = 0, endReached = true)
        val model = viewModel()

        assertThat(model.uiState.value.catalogState).isEqualTo(CatalogState.END)

        model.onLoadMore()
        advanceUntilIdle()

        // Nothing more to fetch: the widened local window is the whole request.
        assertThat(smartLists.catalogFetches).hasSize(1)
    }

    @Test
    fun `a plain list has nothing to hide`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A"))
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val model = viewModel()

        model.onHideItem(model.uiState.value.items.single())
        model.onRestoreEveryTarget()

        assertThat(smartLists.hidden).isEmpty()
        assertThat(smartLists.restoreCalls).isEqualTo(0)
    }

    @Test
    fun `a like toggle keeps the imported reviewed flag`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 1))
        val item = libraryItem(1, position = 0).copy(reviewed = true, review = null)
        repository.listItems.value = mapOf(LIST_ID to listOf(item))
        val model = viewModel()

        model.onToggleLike(item)

        assertThat(repository.lastReviewed).isTrue()
    }

    @Test
    fun `a like flip is acknowledged and its undo writes the previous like back`() =
        runTest(testDispatcher) {
            repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
            val viewModel = viewModel()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
            val item = viewModel.uiState.value.items.single()

            viewModel.onToggleLike(item)
            viewModel.onUndoLike(item.itemKey, previousLiked = false)

            assertThat(events).containsExactly(
                CustomListWriteEvent.LikeSaved(itemKey = item.itemKey, previousLiked = false),
            )
            val writes = repository.personalWrites
            assertThat(writes).hasSize(2)
            assertThat(writes.first().isLiked).isTrue()
            assertThat(writes.last().isLiked).isFalse()
            collector.cancel()
        }

    @Test
    fun `a failed like flip never announces a saved like`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        repository.failWrites = true
        val viewModel = viewModel()
        val events = mutableListOf<CustomListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

        viewModel.onToggleLike(viewModel.uiState.value.items.single())

        assertThat(events).isEmpty()
        assertThat(viewModel.uiState.value.feedback)
            .isEqualTo(CustomListFeedback.WriteFailed)
        collector.cancel()
    }

    @Test
    fun `a failed item rating never announces a saved rating`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        repository.failWrites = true
        val viewModel = viewModel()
        val events = mutableListOf<CustomListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

        viewModel.onSetItemRating(viewModel.uiState.value.items.single(), rating = 8.0)

        assertThat(events).isEmpty()
        assertThat(viewModel.uiState.value.feedback)
            .isEqualTo(CustomListFeedback.WriteFailed)
        collector.cancel()
    }

    @Test
    fun `a saved item rating is acknowledged`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()
        val events = mutableListOf<CustomListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

        viewModel.onSetItemRating(viewModel.uiState.value.items.single(), rating = 8.0)

        assertThat(events).containsExactly(CustomListWriteEvent.RatingSaved)
        assertThat(viewModel.uiState.value.feedback).isNull()
        collector.cancel()
    }

    @Test
    fun `a failed sheet save keeps the sheet open and reports the failure`() =
        runTest(testDispatcher) {
            repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
            repository.failWrites = true
            val viewModel = viewModel()
            val item = viewModel.uiState.value.items.single()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
            viewModel.onRatingOpen(item)

            viewModel.onSavePersonal(item, rating = 9.0, isLiked = true, review = "رأي", watchedDate = 500L)

            assertThat(repository.personalWrites).isEmpty()
            assertThat(viewModel.uiState.value.ratingTarget).isNotNull()
            assertThat(events).isEmpty()
            assertThat(viewModel.uiState.value.feedback)
                .isEqualTo(CustomListFeedback.WriteFailed)
            collector.cancel()
        }

    @Test
    fun `the sheet's undo puts the previous rating, like, review and watched date back`() =
        runTest(testDispatcher) {
            // The row was never rated: the undo must return it to exactly that, nulls included.
            repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
            val viewModel = viewModel()
            val item = viewModel.uiState.value.items.single()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
            viewModel.onRatingOpen(item)

            viewModel.onSavePersonal(item, rating = 9.0, isLiked = true, review = "رأي", watchedDate = 500L)
            assertThat(viewModel.uiState.value.ratingTarget).isNull()
            val saved = CustomListWriteEvent.PersonalSaved(
                itemKey = item.itemKey,
                rating = null,
                liked = false,
                review = null,
                watchedDate = null,
                reviewed = false,
            )
            assertThat(events).containsExactly(saved)

            viewModel.onUndoPersonal(saved)

            val writes = repository.personalWrites
            assertThat(writes).hasSize(2)
            assertThat(writes.first().rating).isEqualTo(9.0)
            assertThat(writes.first().watchedDate).isEqualTo(500L)
            assertThat(writes.last().rating).isNull()
            assertThat(writes.last().isLiked).isFalse()
            assertThat(writes.last().review).isNull()
            assertThat(writes.last().watchedDate).isNull()
            collector.cancel()
        }

    @Test
    fun `undoing the first of two sheet saves restores that row and leaves the second save intact`() =
        runTest(testDispatcher) {
            val itemA = libraryItem(1, position = 0).copy(
                personalRating = 5.0,
                isLiked = false,
                review = "a-old",
                watchedDate = 100L,
                reviewed = true,
            )
            val itemB = libraryItem(2, position = 1).copy(
                personalRating = 3.0,
                isLiked = true,
                review = "b-old",
                watchedDate = 200L,
            )
            repository.listItems.value = mapOf(LIST_ID to listOf(itemA, itemB))
            val viewModel = viewModel()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onSavePersonal(itemA, rating = 9.0, isLiked = true, review = "a-new", watchedDate = 500L)
            viewModel.onSavePersonal(itemB, rating = 8.0, isLiked = false, review = "b-new", watchedDate = 600L)
            advanceUntilIdle()

            val savedA = CustomListWriteEvent.PersonalSaved(
                itemKey = itemA.itemKey,
                rating = 5.0,
                liked = false,
                review = "a-old",
                watchedDate = 100L,
                reviewed = true,
            )
            val savedB = CustomListWriteEvent.PersonalSaved(
                itemKey = itemB.itemKey,
                rating = 3.0,
                liked = true,
                review = "b-old",
                watchedDate = 200L,
                reviewed = false,
            )
            assertThat(events).containsExactly(savedA, savedB).inOrder()

            // The undo tap on the first snackbar, shown while the second save already landed.
            viewModel.onUndoPersonal(savedA)
            advanceUntilIdle()

            val writes = repository.personalWrites
            assertThat(writes).hasSize(3)
            val aWrites = writes.filter { it.itemKey == itemA.itemKey }
            assertThat(aWrites.map { it.rating }).containsExactly(9.0, 5.0).inOrder()
            assertThat(aWrites.last().isLiked).isFalse()
            assertThat(aWrites.last().review).isEqualTo("a-old")
            assertThat(aWrites.last().watchedDate).isEqualTo(100L)
            assertThat(aWrites.last().reviewed).isTrue()
            // B keeps exactly its saved values: no undo write ever touched it.
            val bWrites = writes.filter { it.itemKey == itemB.itemKey }
            assertThat(bWrites).hasSize(1)
            assertThat(bWrites.single().rating).isEqualTo(8.0)
            assertThat(bWrites.single().isLiked).isFalse()
            assertThat(bWrites.single().review).isEqualTo("b-new")
            assertThat(bWrites.single().watchedDate).isEqualTo(600L)
            collector.cancel()
        }

    @Test
    fun `undoing the second of two sheet saves restores that row and leaves the first save intact`() =
        runTest(testDispatcher) {
            val itemA = libraryItem(1, position = 0).copy(
                personalRating = 5.0,
                isLiked = false,
                review = "a-old",
                watchedDate = 100L,
            )
            val itemB = libraryItem(2, position = 1).copy(
                personalRating = 3.0,
                isLiked = true,
                review = "b-old",
                watchedDate = 200L,
                reviewed = true,
            )
            repository.listItems.value = mapOf(LIST_ID to listOf(itemA, itemB))
            val viewModel = viewModel()
            val events = mutableListOf<CustomListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onSavePersonal(itemA, rating = 9.0, isLiked = true, review = "a-new", watchedDate = 500L)
            viewModel.onSavePersonal(itemB, rating = 8.0, isLiked = false, review = "b-new", watchedDate = 600L)
            advanceUntilIdle()

            val savedB = CustomListWriteEvent.PersonalSaved(
                itemKey = itemB.itemKey,
                rating = 3.0,
                liked = true,
                review = "b-old",
                watchedDate = 200L,
                reviewed = true,
            )
            assertThat(events).hasSize(2)
            assertThat(events.last()).isEqualTo(savedB)

            viewModel.onUndoPersonal(savedB)
            advanceUntilIdle()

            val writes = repository.personalWrites
            assertThat(writes).hasSize(3)
            val bWrites = writes.filter { it.itemKey == itemB.itemKey }
            assertThat(bWrites.map { it.rating }).containsExactly(8.0, 3.0).inOrder()
            assertThat(bWrites.last().isLiked).isTrue()
            assertThat(bWrites.last().review).isEqualTo("b-old")
            assertThat(bWrites.last().watchedDate).isEqualTo(200L)
            assertThat(bWrites.last().reviewed).isTrue()
            // A keeps exactly its saved values: undoing B never rewound A.
            val aWrites = writes.filter { it.itemKey == itemA.itemKey }
            assertThat(aWrites).hasSize(1)
            assertThat(aWrites.single().rating).isEqualTo(9.0)
            assertThat(aWrites.single().isLiked).isTrue()
            assertThat(aWrites.single().review).isEqualTo("a-new")
            assertThat(aWrites.single().watchedDate).isEqualTo(500L)
            collector.cancel()
        }

    @Test
    fun `a season row paints the series backdrop from the cached show`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 1))
        repository.listItems.value = mapOf(
            LIST_ID to listOf(seasonItem(showId = SHOW_ID, meta = ListMeta(rating = 9.5, year = 2008))),
        )
        details.details.value = showDetails(backdropPath = "/show-backdrop.jpg")

        val item = viewModel().uiState.value.items.single()

        assertThat(item.itemKey).isEqualTo("tv:$SHOW_ID:s1")
        assertThat(item.meta?.stillPath).isEqualTo("/show-backdrop.jpg")
        assertThat(item.meta?.rating).isEqualTo(9.5)
        assertThat(item.meta?.year).isEqualTo(2008)
    }

    private fun seasonItem(showId: Long, meta: ListMeta?) = ListItem(
        itemKey = "tv:$showId:s1",
        itemType = ListItemType.SEASON,
        title = "الموسم 1",
        subtitle = null,
        workTitle = "Breaking Bad",
        imagePath = "/season.jpg",
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = 0,
        meta = meta,
    )

    private fun showDetails(backdropPath: String?) = MediaDetails(
        mediaId = SHOW_ID,
        mediaType = "tv",
        title = "Breaking Bad",
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = null,
        backdropPath = backdropPath,
        releaseDate = "2008-01-20",
        runtime = 45,
        status = "Ended",
        homepage = null,
        genres = emptyList(),
        externalIds = null,
        imdbRating = null,
        numberOfSeasons = 5,
        numberOfEpisodes = 62,
        seasons = emptyList(),
        cast = emptyList(),
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 0L,
    )

    @Test
    fun `moving an item reorders optimistically and persists the new order`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0),
                libraryItem(2, position = 1),
                libraryItem(3, position = 2),
            ),
        )
        val viewModel = viewModel()

        viewModel.onMove(from = 0, to = 2)

        assertThat(viewModel.uiState.value.items.map { it.itemKey })
            .containsExactly("movie:2", "movie:3", "movie:1").inOrder()
        assertThat(repository.reordered.single().first).isEqualTo(LIST_ID)
        assertThat(repository.reordered.single().second)
            .containsExactly("movie:2", "movie:3", "movie:1").inOrder()
    }

    @Test
    fun `a failed reorder puts the previous order back and reports the failure`() =
        runTest(testDispatcher) {
            repository.listItems.value = mapOf(
                LIST_ID to listOf(
                    libraryItem(1, position = 0),
                    libraryItem(2, position = 1),
                    libraryItem(3, position = 2),
                ),
            )
            repository.failWrites = true
            val viewModel = viewModel()

            viewModel.onMove(from = 0, to = 2)

            // The screen goes back to what Room still holds instead of keeping the phantom order.
            assertThat(viewModel.uiState.value.items.map { it.itemKey })
                .containsExactly("movie:1", "movie:2", "movie:3").inOrder()
            assertThat(viewModel.uiState.value.feedback)
                .isEqualTo(CustomListFeedback.WriteFailed)
        }

    @Test
    fun `a move with an out of range source is ignored`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onMove(from = 9, to = 0)

        assertThat(repository.reordered).isEmpty()
    }

    @Test
    fun `a move that lands on the same index is ignored`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onMove(from = 0, to = 0)

        assertThat(repository.reordered).isEmpty()
    }

    @Test
    fun `remove delegates to the repository`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(7, position = 0)))
        val viewModel = viewModel()

        viewModel.onRemove(libraryItem(7, position = 0))

        assertThat(repository.removed).containsExactly(LIST_ID to "movie:7")
    }

    @Test
    fun `share opens for the list, keys on its stable id and reports minting failure`() =
        runTest(testDispatcher) {
            repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 1))
            val backups = FakeCloudBackupRepository()
            val viewModel = viewModel(backups)

            viewModel.onShare()

            assertThat(viewModel.uiState.value.shareListName).isEqualTo("A")
            assertThat(viewModel.uiState.value.shareListId).isEqualTo("app-$LIST_ID")
            assertThat(backups.lastListShareId).isEqualTo("app-$LIST_ID")
            // Signed out in the test double: minting fails, the dialog says so instead of hanging.
            assertThat(viewModel.uiState.value.sharePending).isFalse()
            assertThat(viewModel.uiState.value.shareLiveLink).isNull()
            assertThat(viewModel.uiState.value.shareFailed).isTrue()

            viewModel.onShareDismiss()

            assertThat(viewModel.uiState.value.shareListName).isNull()
            assertThat(viewModel.uiState.value.shareFailed).isFalse()
        }

    @Test
    fun `successful revoke clears the link and reports it revoked`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 1))
        val backups = FakeCloudBackupRepository().apply {
            listShareResult = CloudResult.Success("https://shownow.pages.dev/share?file=f&token=t")
            revokeListResult = CloudResult.Success(Unit)
        }
        val viewModel = viewModel(backups)
        viewModel.onShare()
        assertThat(viewModel.uiState.value.shareLiveLink).isNotNull()

        viewModel.onRevokeLiveLink()

        assertThat(backups.lastRevokeListId).isEqualTo("app-$LIST_ID")
        val state = viewModel.uiState.value
        assertThat(state.shareLiveLink).isNull()
        assertThat(state.shareRevoked).isTrue()
        assertThat(state.shareRevoking).isFalse()
        assertThat(state.shareFailed).isFalse()
    }

    @Test
    fun `failed revoke keeps the link and says the revocation failed`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 1))
        val backups = FakeCloudBackupRepository().apply {
            listShareResult = CloudResult.Success("https://shownow.pages.dev/share?file=f&token=t")
            revokeListResult = CloudResult.Failure(CloudFailure.NETWORK)
        }
        val viewModel = viewModel(backups)
        viewModel.onShare()

        viewModel.onRevokeLiveLink()

        val state = viewModel.uiState.value
        assertThat(state.shareLiveLink).isNotNull()
        assertThat(state.shareRevoked).isFalse()
        assertThat(state.shareRevoking).isFalse()
        assertThat(state.shareFailed).isTrue()
    }

    @Test
    fun `picking an item enters the selection mode and counts it`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        val viewModel = viewModel()

        viewModel.onToggleSelection(libraryItem(1, position = 0))

        val state = viewModel.uiState.value
        assertThat(state.selectionMode).isTrue()
        assertThat(state.selectedKeys).containsExactly("movie:1")
        assertThat(state.selectedCount).isEqualTo(1)
    }

    @Test
    fun `picking the same item twice unpicks it`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onToggleSelection(libraryItem(1, position = 0))
        viewModel.onToggleSelection(libraryItem(1, position = 0))

        assertThat(viewModel.uiState.value.selectedKeys).isEmpty()
    }

    @Test
    fun `select all stores the keys the screen shows`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        val viewModel = viewModel()

        viewModel.onSelectAll(setOf("movie:1", "movie:2"))

        assertThat(viewModel.uiState.value.selectedKeys)
            .containsExactly("movie:1", "movie:2")
    }

    @Test
    fun `deleting the selection removes the rows at once and offers the undo`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0),
                libraryItem(2, position = 1),
                libraryItem(3, position = 2),
            ),
        )
        val viewModel = viewModel()
        viewModel.onSelectAll(setOf("movie:1", "movie:2", "movie:3"))
        viewModel.onToggleSelection(libraryItem(3, position = 2))

        viewModel.onDeleteSelected()

        val state = viewModel.uiState.value
        assertThat(state.items.map { it.itemKey }).containsExactly("movie:3")
        assertThat(state.selectionMode).isFalse()
        assertThat(state.pendingUndo?.count).isEqualTo(2)
    }

    @Test
    fun `the undo puts the removed items back`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        val viewModel = viewModel()

        viewModel.onRemove(libraryItem(1, position = 0))
        assertThat(viewModel.uiState.value.pendingUndo?.count).isEqualTo(1)

        viewModel.onUndoRemoval()

        assertThat(viewModel.uiState.value.pendingUndo).isNull()
        assertThat(repository.listItems.value[LIST_ID]?.map { it.itemKey })
            .containsExactly("movie:1", "movie:2").inOrder()
    }

    @Test
    fun `dismissing the undo keeps the removal`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onRemove(libraryItem(1, position = 0))
        viewModel.onUndoDismissed()

        assertThat(viewModel.uiState.value.pendingUndo).isNull()
        assertThat(repository.listItems.value[LIST_ID]).isEmpty()
    }

    @Test
    fun `the saved order is applied to the visible items`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "A").copy(sortMode = ListSortMode.NAME),
        )
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0, title = "سوري"),
                libraryItem(2, position = 1, title = "أحمد"),
                libraryItem(3, position = 2, title = "محمد"),
            ),
        )
        val viewModel = viewModel()

        // The Arabic alphabet orders س before م, so «سوري» comes before «محمد».
        assertThat(viewModel.uiState.value.visibleItems.map { it.title })
            .containsExactly("أحمد", "سوري", "محمد").inOrder()
    }

    @Test
    fun `the saved filter keeps only the chosen kind`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "A").copy(typeFilter = ListTypeFilter.TV),
        )
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0),
                libraryItem(2, position = 1, mediaType = "tv"),
            ),
        )
        val viewModel = viewModel()

        assertThat(viewModel.uiState.value.visibleItems.map { it.itemKey })
            .containsExactly("tv:2")
    }

    @Test
    fun `changing the order saves it on the list`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A"))
        val viewModel = viewModel()

        viewModel.onSortModeChange(ListSortMode.RATING)

        assertThat(repository.viewUpdates.single())
            .isEqualTo(Triple(LIST_ID, ListSortMode.RATING, ListTypeFilter.ALL))
    }

    @Test
    fun `loading another list drops the undo of the previous one`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID), customList(id = OTHER_ID))
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        val viewModel = viewModel()
        viewModel.onRemove(repository.listItems.value.getValue(LIST_ID).first())
        assertThat(viewModel.uiState.value.pendingUndo).isNotNull()

        viewModel.load(OTHER_ID)
        viewModel.onUndoRemoval()

        assertThat(viewModel.uiState.value.pendingUndo).isNull()
        assertThat(repository.restored).isEmpty()
    }

    @Test
    fun `the undo keeps a move made after the removal`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0),
                libraryItem(2, position = 1),
                libraryItem(3, position = 2),
            ),
        )
        val viewModel = viewModel()
        viewModel.onRemove(repository.listItems.value.getValue(LIST_ID).first())

        // The user reorders what is left before deciding to undo.
        viewModel.onMove(from = 0, to = 1)
        viewModel.onUndoRemoval()

        // The removed row goes back to its own place; the later move stays as the user left it.
        assertThat(repository.restored.single().second)
            .containsExactly("movie:1", "movie:3", "movie:2").inOrder()
    }

    @Test
    fun `deleting a selection that is already gone offers no undo`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()
        viewModel.onToggleSelection(viewModel.uiState.value.items.first())

        // The row disappears behind this screen's back (another screen removed it).
        repository.listItems.value = mapOf(LIST_ID to emptyList())
        viewModel.onDeleteSelected()

        assertThat(viewModel.uiState.value.pendingUndo).isNull()
        assertThat(viewModel.uiState.value.selectionMode).isFalse()
    }

    @Test
    fun `changing the order leaves the reorder mode`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        val viewModel = viewModel()
        viewModel.onToggleReorderMode()

        viewModel.onSortModeChange(ListSortMode.NAME)

        assertThat(viewModel.uiState.value.reorderMode).isFalse()
    }

    @Test
    fun `an item can become the list cover and give it back`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID))
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()
        val item = viewModel.uiState.value.items.first()

        viewModel.onToggleItemCover(item)

        assertThat(repository.coverUpdates.single())
            .isEqualTo(Triple(LIST_ID, ListCoverMode.ITEM, "movie:1"))
    }

    @Test
    fun `the item that is already the cover takes it back`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID).copy(coverMode = ListCoverMode.ITEM, coverItemKey = "movie:1"),
        )
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onToggleItemCover(viewModel.uiState.value.items.first())

        assertThat(repository.coverUpdates.single())
            .isEqualTo(Triple(LIST_ID, ListCoverMode.AUTO, null))
    }

    private companion object {
        const val LIST_ID = 7L
        const val OTHER_ID = 8L
        const val SHOW_ID = 1396L
    }
}

/** Only [observeDetails] matters here: the list row needs the cached show backdrop. */
private class FakeDetailsRepository : DetailsRepository {

    val details = MutableStateFlow<MediaDetails?>(null)

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> =
        details

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? = details.value

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        force: Boolean,
    ): SeasonDetails = error("unused in these tests")

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        flowOf(null)

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = error("unused")

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = error("unused")

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) = error("unused")

    override suspend fun setRating(media: MediaSummary, rating: Double?) = error("unused")

    override suspend fun setReview(media: MediaSummary, review: String?) = error("unused")

    override suspend fun rememberTitle(media: MediaSummary) = Unit

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = flowOf(emptyList())

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) = error("unused")

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = error("unused")

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = flowOf(false)

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = error("unused")

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = error("unused")

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) = Unit

    override suspend fun watchedEpisodeCount(showId: Long): Int = 0
}
