package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.CharacterCastMember
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** A search that answered «لا نتائج» while the request had actually blown up. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddPickerSearchFailureTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(dispatcher)

    private val browse = FakeBrowseRepository()

    private fun episodes(): AddEpisodesViewModel = AddEpisodesViewModel(
        library = FakeLibraryRepository(),
        browse = browse,
        details = FakeMediaDetailsRepository(),
        context = FakeContext(),
    ).also { it.bind(LIST_ID) }

    private fun characters(): AddCharactersViewModel = AddCharactersViewModel(
        library = FakeLibraryRepository(),
        browse = browse,
        characterCast = FakeCharacterCastRepository(),
    ).also { it.bind(LIST_ID) }

    @Test
    fun `episodes search failure is reported instead of no results`() = runTest(dispatcher) {
        browse.failing = true
        val viewModel = episodes()

        viewModel.onQueryChange("br")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.searchFailed).isTrue()
        assertThat(state.results).isEmpty()
        assertThat(state.searching).isFalse()
    }

    @Test
    fun `episodes retry reruns the same query and clears the failure`() = runTest(dispatcher) {
        browse.failing = true
        val viewModel = episodes()
        viewModel.onQueryChange("br")
        advanceUntilIdle()

        browse.failing = false
        browse.hits["br"] = listOf(SearchResult.Media(media(1, "tv", "Breaking Bad")))
        viewModel.onRetrySearch()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.searchFailed).isFalse()
        assertThat(state.results.map { it.title }).containsExactly("Breaking Bad")
        assertThat(browse.queries).containsExactly("br", "br").inOrder()
    }

    @Test
    fun `characters search failure is reported instead of no results`() = runTest(dispatcher) {
        browse.failing = true
        val viewModel = characters()

        viewModel.onQueryChange("ma")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.searchFailed).isTrue()
        assertThat(state.results).isEmpty()
        assertThat(state.searching).isFalse()
    }

    @Test
    fun `characters retry reruns the same query and clears the failure`() = runTest(dispatcher) {
        browse.failing = true
        val viewModel = characters()
        viewModel.onQueryChange("ma")
        advanceUntilIdle()

        browse.failing = false
        browse.hits["ma"] = listOf(SearchResult.Media(media(2, "movie", "The Matrix")))
        viewModel.onRetrySearch()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.searchFailed).isFalse()
        assertThat(state.results.map { it.title }).containsExactly("The Matrix")
        assertThat(browse.queries).containsExactly("ma", "ma").inOrder()
    }

    private fun media(id: Long, kind: String, title: String) = MediaSummary(
        mediaId = id,
        mediaType = kind,
        title = title,
        originalTitle = null,
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = "2008-01-20",
    )

    /** Answers from its own data, so a retry returning hits is the fake changing state. */
    private class FakeBrowseRepository : BrowseRepository {

        var failing = false
        val hits = mutableMapOf<String, List<SearchResult>>()
        val queries = mutableListOf<String>()

        override fun browsePaging(filters: BrowseFilters) = error("unused")

        override suspend fun refresh(filters: BrowseFilters) = Unit

        override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

        override suspend fun watchProviders(
            kind: MediaKind,
            region: String,
        ): List<WatchProvider> = emptyList()

        override suspend fun search(query: String): List<SearchResult> {
            queries += query
            if (failing) throw IOException("offline")
            return hits[query].orEmpty()
        }

        override suspend fun personDetail(personId: Long): PersonDetail = error("unused")
    }

    private class FakeCharacterCastRepository : CharacterCastRepository {

        override suspend fun cast(mediaId: Long, isMovie: Boolean): List<CharacterCastMember>? = emptyList()
    }

    private companion object {
        const val LIST_ID = 7L
    }
}
