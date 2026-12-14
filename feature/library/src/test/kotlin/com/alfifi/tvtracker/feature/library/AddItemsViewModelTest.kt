package com.alfifi.tvtracker.feature.library

import androidx.paging.PagingData
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** Rebinding the add sheet: the previous list's keys and search must never land on the new sheet. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddItemsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val browse = FakeAddItemsBrowseRepository()

    private fun viewModel(repository: LibraryRepository = library) = AddItemsViewModel(
        library = repository,
        browse = browse,
        enrichment = FakeListEnrichmentRepository(),
    )

    // Regression: a stale existing-keys load for list A must not overwrite list B's session.
    @Test
    fun `bind cancels the prior existing-keys load so list A keys never mark list B items`() =
        runTest(testDispatcher) {
            library.listItems.value = mapOf(
                1L to listOf(libraryItem(mediaId = 1, position = 0)),
                2L to listOf(libraryItem(mediaId = 2, position = 0)),
            )
            browse.hits["br"] = listOf(
                SearchResult.Media(mediaSummary(mediaId = 1)),
                SearchResult.Media(mediaSummary(mediaId = 2)),
            )
            val viewModel = viewModel()

            viewModel.bind(1L)
            viewModel.bind(2L)
            runCurrent()

            viewModel.onQueryChange("br")
            advanceTimeBy(400)
            runCurrent()

            val options = viewModel.uiState.value.options.associateBy { it.ref.itemKey }
            assertThat(options.getValue("movie:1").alreadyAdded).isFalse()
            assertThat(options.getValue("movie:2").alreadyAdded).isTrue()
        }

    // Regression: a search still debouncing for the previous sheet must not fire on the new one.
    @Test
    fun `bind cancels a debouncing search from the previous sheet`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.bind(1L)
        runCurrent()
        viewModel.onQueryChange("br")

        viewModel.bind(2L)
        advanceTimeBy(400)
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.listId).isEqualTo(2L)
        assertThat(state.query).isEmpty()
        assertThat(browse.queries).isEmpty()
    }

    // Regression: search -> select -> confirm records the chosen keys and resets the sheet.
    @Test
    fun `confirm adds the chosen items and resets to a fresh sheet for the same list`() =
        runTest(testDispatcher) {
            browse.hits["br"] = listOf(
                SearchResult.Media(mediaSummary(mediaId = 1)),
                SearchResult.Media(mediaSummary(mediaId = 2)),
            )
            val viewModel = viewModel()
            viewModel.bind(7L)
            runCurrent()
            viewModel.onQueryChange("br")
            advanceTimeBy(400)
            runCurrent()

            viewModel.onToggle("movie:2")
            viewModel.onConfirm()
            runCurrent()

            assertThat(library.addedItems.map { it.second.first.itemKey }).containsExactly("movie:2")
            assertThat(library.addedItems.map { it.first }).containsExactly(7L)
            val state = viewModel.uiState.value
            assertThat(state.listId).isEqualTo(7L)
            assertThat(state.options).isEmpty()
            assertThat(state.selected).isEmpty()
        }

    // Regression: select-all must skip items already in the list instead of re-adding them.
    @Test
    fun `select all picks only items not already in the list`() = runTest(testDispatcher) {
        library.listItems.value = mapOf(7L to listOf(libraryItem(mediaId = 2, position = 0)))
        browse.hits["br"] = listOf(
            SearchResult.Media(mediaSummary(mediaId = 1)),
            SearchResult.Media(mediaSummary(mediaId = 2)),
        )
        val viewModel = viewModel()
        viewModel.bind(7L)
        runCurrent()
        viewModel.onQueryChange("br")
        advanceTimeBy(400)
        runCurrent()

        viewModel.onSelectAll()

        assertThat(viewModel.uiState.value.selected).containsExactly("movie:1")
    }

    // Regression: two rapid confirms while the first write is in flight issue exactly one addItems call.
    @Test
    fun `two rapid confirms issue exactly one addItems call`() = runTest(testDispatcher) {
        val gated = GatedLibraryRepository(library)
        gated.gateAddItems = true
        browse.hits["br"] = listOf(SearchResult.Media(mediaSummary(mediaId = 1)))
        val viewModel = viewModel(repository = gated)
        viewModel.bind(7L)
        runCurrent()
        viewModel.onQueryChange("br")
        advanceTimeBy(400)
        runCurrent()
        viewModel.onToggle("movie:1")

        viewModel.onConfirm()
        runCurrent()
        viewModel.onConfirm()
        runCurrent()
        assertThat(gated.addItemsCalls).isEqualTo(1)

        gated.releaseAddItems()
        runCurrent()

        assertThat(gated.addItemsCalls).isEqualTo(1)
        assertThat(library.addedItems.map { it.second.first.itemKey }).containsExactly("movie:1")
        assertThat(viewModel.uiState.value.options).isEmpty()
        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    // Regression: two rapid pastes while the first write is in flight issue exactly one addToList call.
    @Test
    fun `two rapid pastes issue exactly one addToList call`() = runTest(testDispatcher) {
        val gated = GatedLibraryRepository(library)
        gated.gateAddToList = true
        val viewModel = viewModel(repository = gated)
        viewModel.bind(7L)
        runCurrent()
        viewModel.onPasteChange("tv:1396")

        viewModel.onPasteSubmit()
        runCurrent()
        viewModel.onPasteSubmit()
        runCurrent()
        assertThat(gated.addToListCalls).isEqualTo(1)

        gated.releaseAddToList()
        runCurrent()

        assertThat(gated.addToListCalls).isEqualTo(1)
        assertThat(library.added).containsExactly(7L to "tv:1396")
    }

    /** Delegates to the shared fake but holds writes open until the test releases the gate. */
    private class GatedLibraryRepository(
        private val delegate: FakeLibraryRepository,
    ) : LibraryRepository by delegate {

        var gateAddItems = false
        var addItemsCalls = 0
        private val addItemsGate = CompletableDeferred<Unit>()

        var gateAddToList = false
        var addToListCalls = 0
        private val addToListGate = CompletableDeferred<Unit>()

        override suspend fun addItems(
            listId: Long,
            items: List<Pair<ListItemRef, ListItemSnapshot>>,
            afterKey: String?,
        ) {
            addItemsCalls++
            if (gateAddItems) addItemsGate.await()
            delegate.addItems(listId, items, afterKey)
        }

        fun releaseAddItems() {
            addItemsGate.complete(Unit)
        }

        override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) {
            addToListCalls++
            if (gateAddToList) addToListGate.await()
            delegate.addToList(listId, ref, snapshot)
        }

        fun releaseAddToList() {
            addToListGate.complete(Unit)
        }
    }

    /** Answers from its own hit map and records every query, so a debounced search is observable. */
    private class FakeAddItemsBrowseRepository : BrowseRepository {

        val hits = mutableMapOf<String, List<SearchResult>>()
        val queries = mutableListOf<String>()

        override suspend fun search(query: String): List<SearchResult> {
            queries += query
            return hits[query].orEmpty()
        }

        override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> =
            flowOf(PagingData.empty())

        override suspend fun refresh(filters: BrowseFilters) = Unit

        override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

        override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> = emptyList()

        override suspend fun personDetail(personId: Long): PersonDetail = error("unused")
    }
}
