package com.alfifi.tvtracker.feature.browse

import androidx.paging.PagingData
import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.testing.fake.FakeAppPreferencesSource
import com.alfifi.tvtracker.core.testing.fake.FakeRankRepository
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
import java.io.IOException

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
    fun `anime tab is an independent series-only category`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.pagingData.collect { } }
        backgroundScope.launch { viewModel.uiState.collect { } }
        runCurrent()

        viewModel.onTabSelected(BrowseTab.ANIME)
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.tab).isEqualTo(BrowseTab.ANIME)
        assertThat(state.filters.kind).isEqualTo(MediaKind.SERIES)
        assertThat(state.filters.animeOnly).isTrue()
        val last = repository.requested.last()
        assertThat(last.kind).isEqualTo(MediaKind.SERIES)
        assertThat(last.animeOnly).isTrue()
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
    fun `a section-less entry opens Discover even with a saved Trending query`() =
        runTest(testDispatcher) {
            preferences.initial = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.TRENDING)
            val viewModel = viewModel()
            backgroundScope.launch { viewModel.pagingData.collect { } }
            backgroundScope.launch { viewModel.uiState.collect { } }
            runCurrent()

            viewModel.onAnimeScopeSelected(kind = MediaKind.MOVIE, animeOnly = false)
            runCurrent()

            assertThat(viewModel.uiState.value.filters.mode).isEqualTo(BrowseMode.DISCOVER)
            assertThat(viewModel.uiState.value.tab).isEqualTo(BrowseTab.MOVIES)
            assertThat(repository.requested.last().mode).isEqualTo(BrowseMode.DISCOVER)
        }

    @Test
    fun `filters applied inside a drill-down are not persisted`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect { } }
        runCurrent()
        val updated = BrowseFilters(
            kind = MediaKind.MOVIE,
            mode = BrowseMode.TRENDING,
            year = 2024,
        )

        viewModel.onFiltersApplied(updated, persist = false)

        assertThat(viewModel.uiState.value.filters.year).isEqualTo(2024)
        assertThat(preferences.saved).isEmpty()
    }

    @Test
    fun `selecting the Trending tab clears Discover filters`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect { } }
        runCurrent()
        viewModel.onFiltersApplied(
            BrowseFilters(year = 2024, providerIds = setOf(8), minImdbVotes = 500),
        )

        viewModel.onTabSelected(BrowseTab.TRENDING)

        val state = viewModel.uiState.value.filters
        assertThat(state.mode).isEqualTo(BrowseMode.TRENDING)
        assertThat(state.year).isNull()
        assertThat(state.providerIds).isEmpty()
        assertThat(state.minImdbVotes).isEqualTo(BrowseFilters.DEFAULT_MIN_IMDB_VOTES)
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
    fun `identical in-flight ranking refreshes coalesce and a new key cancels the old one`() =
        runTest(testDispatcher) {
            ranks.hang = true
            val viewModel = viewModel()
            assertThat(ranks.refreshes)
                .containsExactly(RankBy.VOTES to BrowseFilters().minImdbVotes)

            // Same (rankBy, minImdbVotes) while active: no duplicate launch, no cancellation.
            viewModel.onFiltersApplied(BrowseFilters())
            assertThat(ranks.refreshes).hasSize(1)
            assertThat(ranks.cancelledRefreshes).isEqualTo(0)

            // A different key cancels the in-flight refresh before launching its own.
            viewModel.onFiltersApplied(BrowseFilters(minImdbVotes = 500))
            assertThat(ranks.refreshes).containsExactly(
                RankBy.VOTES to BrowseFilters().minImdbVotes,
                RankBy.VOTES to 500,
            )
            assertThat(ranks.cancelledRefreshes).isEqualTo(1)

            // The replacement is itself deduped while active.
            viewModel.onFiltersApplied(BrowseFilters(minImdbVotes = 500))
            assertThat(ranks.refreshes).hasSize(2)
        }

    @Test
    fun `a throwing ranking refresh does not crash and does not block later refreshes`() =
        runTest(testDispatcher) {
            ranks.failure = IOException("offline")
            val viewModel = viewModel()
            assertThat(ranks.refreshes).hasSize(1)

            viewModel.onFiltersApplied(BrowseFilters(sort = SortOption.RATING, minImdbVotes = 500))
            assertThat(ranks.refreshes.last()).isEqualTo(RankBy.RATING to 500)

            ranks.failure = null
            viewModel.onFiltersApplied(BrowseFilters())
            assertThat(ranks.refreshes.last())
                .isEqualTo(RankBy.VOTES to BrowseFilters().minImdbVotes)

            // The completed job no longer dedupes: the identical refresh launches again.
            val before = ranks.refreshes.size
            viewModel.onFiltersApplied(BrowseFilters())
            assertThat(ranks.refreshes).hasSize(before + 1)
        }

    @Test
    fun `date-sorted feeds never consult the global ranking`() = runTest(testDispatcher) {
        preferences.initial = BrowseFilters(sort = SortOption.NEWEST)

        viewModel()

        assertThat(ranks.refreshes).isEmpty()
    }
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
