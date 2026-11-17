package com.alfifi.tvtracker.feature.browse

import androidx.paging.PagingData
import app.cash.turbine.test
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.SearchResult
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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** A swallowed metadata failure used to render an empty filter section with no way out. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowseMetadataFailureTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(dispatcher)

    private val repository = FlakyMetadataRepository()
    private val preferences = StaticBrowsePreferences()
    private val ranks = NoopRankRepository()
    private val appPreferences = StaticAppPreferencesSource()

    @Test
    fun `genre failure is exposed alone and retry recovers only that section`() =
        runTest(dispatcher) {
            val viewModel = BrowseViewModel(repository, preferences, ranks, appPreferences)

            viewModel.uiState.test {
                val failed = expectMostRecentItem()
                assertThat(failed.genresFailed).isTrue()
                assertThat(failed.providersFailed).isFalse()
                assertThat(failed.genres).isEmpty()
                assertThat(failed.providers).isEqualTo(repository.providersByKind.getValue(MediaKind.MOVIE))

                repository.failGenres = false
                viewModel.onRetryMetadata()
                runCurrent()

                val recovered = expectMostRecentItem()
                assertThat(recovered.genresFailed).isFalse()
                assertThat(recovered.providersFailed).isFalse()
                assertThat(recovered.genres).isEqualTo(repository.genresByKind.getValue(MediaKind.MOVIE))
                assertThat(repository.genreKinds).containsExactly(MediaKind.MOVIE, MediaKind.MOVIE)
                assertThat(repository.providerKinds).containsExactly(MediaKind.MOVIE, MediaKind.MOVIE)
                cancelAndIgnoreRemainingEvents()
            }
        }
}

/** Throws for genres until [failGenres] is cleared; both lists come from the fake's own catalogs. */
private class FlakyMetadataRepository : BrowseRepository {

    var failGenres = true
    val genreKinds = mutableListOf<MediaKind>()
    val providerKinds = mutableListOf<MediaKind>()

    val genresByKind = mapOf(
        MediaKind.MOVIE to listOf(Genre(id = 28, name = "Action")),
        MediaKind.SERIES to listOf(Genre(id = 18, name = "Drama")),
    )
    val providersByKind = mapOf(
        MediaKind.MOVIE to listOf(WatchProvider(id = 8, name = "Netflix", logoPath = null)),
        MediaKind.SERIES to listOf(WatchProvider(id = 9, name = "OSN", logoPath = null)),
    )

    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> =
        flowOf(PagingData.empty())

    override suspend fun refresh(filters: BrowseFilters) = Unit

    override suspend fun genres(kind: MediaKind): List<Genre> {
        genreKinds += kind
        if (failGenres) throw IOException("genres offline")
        return genresByKind.getValue(kind)
    }

    override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> {
        providerKinds += kind
        return providersByKind.getValue(kind)
    }

    override suspend fun search(query: String): List<SearchResult> = emptyList()

    override suspend fun personDetail(personId: Long): PersonDetail = PersonDetail(
        person = PersonSummary(
            id = personId,
            name = "Person",
            profilePath = null,
            knownForDepartment = null,
        ),
        biography = null,
        birthday = null,
        placeOfBirth = null,
        credits = emptyList(),
    )
}

private class StaticBrowsePreferences : BrowsePreferences {
    override val filters: Flow<BrowseFilters> = MutableStateFlow(BrowseFilters())
    override val searchHistory: Flow<List<String>> = MutableStateFlow(emptyList())
    override suspend fun save(filters: BrowseFilters) = Unit
    override suspend fun addSearchTerm(term: String): List<String> = emptyList()
}

private class NoopRankRepository : RankRepository {
    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> = emptyList()
    override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? = null
    override suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> =
        emptyList()
}

private class StaticAppPreferencesSource : AppPreferencesSource {
    override val preferences: Flow<AppPreferences> = MutableStateFlow(AppPreferences())
}
