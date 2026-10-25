package com.alfifi.tvtracker.feature.browse

import androidx.paging.PagingData
import app.cash.turbine.test
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeBrowseRepository()
    private val preferences = FakeBrowsePreferences()
    private val ranks = FakeRankRepository()
    private val appPreferences = FakeAppPreferencesSource()

    private fun viewModel() = BrowseViewModel(repository, preferences, ranks, appPreferences)

    @Test
    fun `restores the saved query and maps it to a tab`() = runTest(testDispatcher) {
        preferences.initial = BrowseFilters(kind = MediaKind.SERIES, sort = SortOption.RATING)

        val viewModel = viewModel()

        viewModel.uiState.test {
            val state = expectMostRecentItem()
            assertThat(state.tab).isEqualTo(BrowseTab.SERIES)
            assertThat(state.filters.kind).isEqualTo(MediaKind.SERIES)
            assertThat(state.filters.sort).isEqualTo(SortOption.RATING)
        }
        assertThat(repository.requestedGenres).contains(MediaKind.SERIES)
    }

    @Test
    fun `selecting a tab requests paging for the matching query`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.pagingData.collect { } }
        runCurrent()

        viewModel.onTabSelected(BrowseTab.SERIES)
        runCurrent()

        val last = repository.requested.last()
        assertThat(last.kind).isEqualTo(MediaKind.SERIES)
        assertThat(last.mode).isEqualTo(BrowseMode.DISCOVER)
    }

    @Test
    fun `trending tab switches mode and keeps the selected kind`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.pagingData.collect { } }
        runCurrent()

        viewModel.onTabSelected(BrowseTab.SERIES)
        runCurrent()
        viewModel.onTabSelected(BrowseTab.TRENDING)
        runCurrent()

        val last = repository.requested.last()
        assertThat(last.mode).isEqualTo(BrowseMode.TRENDING)
        assertThat(last.kind).isEqualTo(MediaKind.SERIES)
    }

    @Test
    fun `applying filters updates state and persists them`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val updated = BrowseFilters(year = 2024, minImdbVotes = 500)

        viewModel.onFiltersApplied(updated)

        viewModel.uiState.test {
            assertThat(expectMostRecentItem().filters).isEqualTo(updated)
        }
        assertThat(preferences.saved.last()).isEqualTo(updated)
    }

    @Test
    fun `refresh clears the cached feed and re-requests paging`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.pagingData.collect { } }
        runCurrent()
        val before = repository.requested.size

        viewModel.onRefresh()
        runCurrent()

        assertThat(repository.refreshed).hasSize(1)
        assertThat(repository.requested.size).isGreaterThan(before)
    }

    @Test
    fun `changing kind reloads filter metadata`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        repository.requestedGenres.clear()

        viewModel.onTrendingKindSelected(MediaKind.SERIES)

        assertThat(repository.requestedGenres).contains(MediaKind.SERIES)
    }

    @Test
    fun `popularity feeds request a fresh global vote ranking on start`() = runTest(testDispatcher) {
        viewModel()

        val refresh = ranks.refreshes.single()
        assertThat(refresh.first).isEqualTo(RankBy.VOTES)
        assertThat(refresh.second).isEqualTo(BrowseFilters().minImdbVotes)
    }

    @Test
    fun `a rating-sorted feed refreshes the score ranking with its own minimum`() =
        runTest(testDispatcher) {
            preferences.initial = BrowseFilters(sort = SortOption.RATING, minImdbVotes = 500)

            viewModel()

            assertThat(ranks.refreshes).containsExactly(RankBy.RATING to 500)
        }

    @Test
    fun `date-sorted feeds never consult the global ranking`() = runTest(testDispatcher) {
        preferences.initial = BrowseFilters(sort = SortOption.NEWEST)

        viewModel()

        assertThat(ranks.refreshes).isEmpty()
    }
}

private class FakeRankRepository : RankRepository {

    /** `(by, minImdbVotes)` of every `refresh` call the ViewModel made. */
    val refreshes = mutableListOf<Pair<RankBy, Int>>()

    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> = emptyList()

    override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? {
        refreshes += by to minImdbVotes
        return emptyList()
    }

    override suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> =
        emptyList()
}

private class FakeBrowsePreferences : BrowsePreferences {

    val saved = mutableListOf<BrowseFilters>()
    private val filtersFlow = MutableStateFlow(BrowseFilters())

    var initial: BrowseFilters
        get() = filtersFlow.value
        set(value) {
            filtersFlow.value = value
        }
    private val historyFlow = MutableStateFlow(emptyList<String>())

    override val filters: Flow<BrowseFilters> = filtersFlow
    override val searchHistory: Flow<List<String>> = historyFlow

    override suspend fun save(filters: BrowseFilters) {
        saved += filters
        filtersFlow.value = filters
    }

    override suspend fun addSearchTerm(term: String): List<String> {
        val updated = listOf(term) + historyFlow.value
        historyFlow.value = updated
        return updated
    }
}

private class FakeBrowseRepository : BrowseRepository {

    val requested = mutableListOf<BrowseFilters>()
    val requestedGenres = mutableListOf<MediaKind>()
    val refreshed = mutableListOf<BrowseFilters>()

    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> {
        requested += filters
        return flowOf(PagingData.empty())
    }

    override suspend fun refresh(filters: BrowseFilters) {
        refreshed += filters
    }

    override suspend fun genres(kind: MediaKind): List<Genre> {
        requestedGenres += kind
        return listOf(Genre(id = 28, name = "Action"))
    }

    override suspend fun watchProviders(
        kind: MediaKind,
        region: String,
    ): List<WatchProvider> = listOf(WatchProvider(id = 8, name = "Netflix", logoPath = null))

    override suspend fun search(query: String): List<SearchResult> = emptyList()

    override suspend fun personDetail(personId: Long): PersonDetail =
        PersonDetail(
            person = PersonSummary(id = personId, name = "Person", profilePath = null, knownForDepartment = null),
            biography = null,
            birthday = null,
            placeOfBirth = null,
            credits = emptyList(),
        )
}

/** The stored preferences; only the title language matters on this screen. */
private class FakeAppPreferencesSource : AppPreferencesSource {
    override val preferences: Flow<AppPreferences> = MutableStateFlow(AppPreferences())
}
