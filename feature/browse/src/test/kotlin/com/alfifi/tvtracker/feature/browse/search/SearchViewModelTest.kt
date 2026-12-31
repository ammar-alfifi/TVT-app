package com.alfifi.tvtracker.feature.browse.search

import androidx.paging.PagingData
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/**
 * The search field owns its text.
 *
 * Every test here is a shape of the old defect: a reply carrying the query from 350 ms ago was
 * written back into the field, so characters vanished mid-word and the caret jumped to the end of
 * the truncated text.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeSearchRepository()
    private val preferences = FakeSearchPreferences()

    private fun viewModel() = SearchViewModel(repository, preferences)

    @Test
    fun `a late answer never rewrites what the user has typed since`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("bre")
        advanceTimeBy(400)
        runCurrent()
        assertThat(repository.queries).containsExactly("bre")

        // The user keeps typing while «bre» is still in flight.
        viewModel.onQueryChange("breaking")
        repository.pending.getValue("bre").complete(listOf(media(1)))
        runCurrent()

        assertThat(viewModel.state.value.query).isEqualTo("breaking")
    }

    @Test
    fun `a trailing space survives the debounced search`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onQueryChange("breaking ")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.state.value.query).isEqualTo("breaking ")
    }

    @Test
    fun `only the answer of the latest query is published`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("bre")
        advanceTimeBy(400)
        runCurrent()

        viewModel.onQueryChange("breaking")
        advanceTimeBy(400)
        runCurrent()
        repository.pending.getValue("breaking").complete(listOf(media(2)))
        runCurrent()
        assertThat(viewModel.state.value.results.map { it.id }).containsExactly(2L)

        // The answer of the superseded query lands late: it must not replace the newer one.
        repository.pending.getValue("bre").complete(listOf(media(1)))
        runCurrent()

        assertThat(viewModel.state.value.results.map { it.id }).containsExactly(2L)
        assertThat(viewModel.state.value.query).isEqualTo("breaking")
    }

    @Test
    fun `a burst of keystrokes issues one request for the final text`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onQueryChange("b")
        advanceTimeBy(100)
        viewModel.onQueryChange("br")
        advanceTimeBy(100)
        viewModel.onQueryChange("bre")
        advanceTimeBy(400)
        runCurrent()

        assertThat(repository.queries).containsExactly("bre")
        assertThat(viewModel.state.value.query).isEqualTo("bre")
    }

    @Test
    fun `a one-character query keeps the text and drops the results`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onQueryChange("b")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.state.value.query).isEqualTo("b")
        assertThat(viewModel.state.value.results).isEmpty()
        assertThat(viewModel.state.value.searched).isFalse()
    }

    @Test
    fun `a history term fills the field as-is`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onHistorySelected("The Wire")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.state.value.query).isEqualTo("The Wire")
    }

    @Test
    fun `opening a result records the current query in history`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.onQueryChange("breaking")

        viewModel.onResultSelected()
        runCurrent()

        assertThat(preferences.searchHistoryFirst()).containsExactly("breaking")
        assertThat(viewModel.history.value).containsExactly("breaking")
    }

    @Test
    fun `فشل الشبكة فشلٌ لا نتيجة فارغة`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        repository.fail = true

        viewModel.onQueryChange("bre")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.state.value.failed).isTrue()
        assertThat(viewModel.state.value.searched).isTrue()
        assertThat(viewModel.state.value.results).isEmpty()
        assertThat(viewModel.state.value.loading).isFalse()

        repository.fail = false
        viewModel.retry()
        runCurrent()
        repository.pending.getValue("bre").complete(listOf(media(3)))
        runCurrent()

        assertThat(viewModel.state.value.failed).isFalse()
        assertThat(viewModel.state.value.results.map { it.id }).containsExactly(3L)
    }

    @Test
    fun `a throwing history stream leaves history empty and a later submit still records`() =
        runTest(testDispatcher) {
            preferences.historyFailure = IOException("corrupt history")
            val viewModel = viewModel()
            runCurrent()

            assertThat(viewModel.history.value).isEmpty()

            preferences.historyFailure = null
            viewModel.onQueryChange("breaking")
            viewModel.onSubmit()
            runCurrent()

            assertThat(viewModel.history.value).containsExactly("breaking")
        }

    @Test
    fun `a throwing addSearchTerm keeps the previous history and a later submit still works`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            runCurrent()

            viewModel.onQueryChange("bre")
            viewModel.onSubmit()
            runCurrent()
            assertThat(viewModel.history.value).containsExactly("bre")

            preferences.addFailure = IOException("disk full")
            viewModel.onQueryChange("breaking")
            viewModel.onSubmit()
            runCurrent()
            assertThat(viewModel.history.value).containsExactly("bre")

            preferences.addFailure = null
            viewModel.onSubmit()
            runCurrent()
            assertThat(viewModel.history.value).containsExactly("breaking", "bre")
        }

    private fun media(id: Long): SearchResult = SearchResult.Media(
        MediaSummary(
            mediaId = id,
            mediaType = "movie",
            title = "Title $id",
            originalTitle = null,
            posterPath = null,
            backdropPath = null,
            overview = null,
            releaseDate = null,
        ),
    )
}

/** Every search stays pending until the test completes it, so a "late" answer can be staged. */
private class FakeSearchRepository : BrowseRepository {

    val queries = mutableListOf<String>()
    val pending = mutableMapOf<String, CompletableDeferred<List<SearchResult>>>()
    var fail = false

    override suspend fun search(query: String): List<SearchResult> {
        queries += query
        if (fail) throw IOException("offline")
        val answer = CompletableDeferred<List<SearchResult>>()
        pending[query] = answer
        return answer.await()
    }

    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> =
        flowOf(PagingData.empty())

    override suspend fun refresh(filters: BrowseFilters) = Unit

    override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

    override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> =
        emptyList()

    override suspend fun personDetail(personId: Long): PersonDetail = error("unused")
}

private class FakeSearchPreferences : BrowsePreferences {

    private val filtersFlow = MutableStateFlow(BrowseFilters())
    private val historyFlow = MutableStateFlow(emptyList<String>())

    /** When set, collecting [searchHistory] throws it (a corrupt DataStore shape). */
    var historyFailure: Throwable? = null

    /** When set, [addSearchTerm] throws it without recording anything. */
    var addFailure: Throwable? = null

    override val filters: Flow<BrowseFilters> = filtersFlow
    override val searchHistory: Flow<List<String>>
        get() = flow {
            historyFailure?.let { throw it }
            emit(historyFlow.value)
        }

    override suspend fun save(filters: BrowseFilters) {
        filtersFlow.value = filters
    }

    override suspend fun addSearchTerm(term: String): List<String> {
        addFailure?.let { throw it }
        val updated = listOf(term) + historyFlow.value
        historyFlow.value = updated
        return updated
    }

    fun searchHistoryFirst(): List<String> = historyFlow.value
}
