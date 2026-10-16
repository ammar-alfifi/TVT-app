package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()

    private fun viewModel() = LibraryViewModel(repository)

    @Test
    fun `loads stats and lists from the repository`() = runTest(testDispatcher) {
        repository.stats.value = LibraryStats(rated = 3, watched = 2, watchlist = 1, liked = 4)
        repository.lists.value = listOf(customList(id = 1), customList(id = 2))

        val state = viewModel().uiState.value

        assertThat(state.stats.rated).isEqualTo(3)
        assertThat(state.stats.liked).isEqualTo(4)
        assertThat(state.lists.map { it.id }).containsExactly(1L, 2L).inOrder()
        assertThat(state.loading).isFalse()
    }

    @Test
    fun `streams the watchlist and watched rows`() = runTest(testDispatcher) {
        repository.watchlist.value = listOf(libraryEntry(mediaId = 1, isInWatchlist = true))
        repository.watched.value = listOf(libraryEntry(mediaId = 2, isWatched = true))

        val state = viewModel().uiState.value

        assertThat(state.watchlist.map { it.mediaId }).containsExactly(1L)
        assertThat(state.watched.map { it.mediaId }).containsExactly(2L)
    }

    @Test
    fun `all kinds are selected by default so counters and lists show the same scope`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()

            assertThat(viewModel.uiState.value.kind).isNull()
            assertThat(repository.requestedKinds).contains(null)
            assertThat(repository.requestedStatKinds).contains(null)
        }

    @Test
    fun `switching the kind re-subscribes the watchlist stream`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onKindSelect(MediaKind.SERIES)

        assertThat(viewModel.uiState.value.kind).isEqualTo(MediaKind.SERIES)
        assertThat(repository.requestedKinds).containsAtLeast(null, "tv")
    }

    @Test
    fun `the counters always follow the active kind filter`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onKindSelect(MediaKind.SERIES)
        viewModel.onKindSelect(MediaKind.MOVIE)
        viewModel.onKindSelect(null)

        assertThat(repository.requestedStatKinds).containsAtLeast("tv", "movie", null).inOrder()
    }

    @Test
    fun `tab filter and sort selections update the state`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onTabSelect(LibraryTab.RATED)
        viewModel.onRatingFilterSelect(RatingFilter.SERIES)
        viewModel.onRatingSortSelect(RatingSort.HIGHEST)

        assertThat(viewModel.uiState.value.tab).isEqualTo(LibraryTab.RATED)
        assertThat(viewModel.uiState.value.ratingFilter).isEqualTo(RatingFilter.SERIES)
        assertThat(viewModel.uiState.value.ratingSort).isEqualTo(RatingSort.HIGHEST)
    }

    @Test
    fun `visible rated applies the kind filter and the rating sort`() {
        val state = LibraryUiState(
            ratingFilter = RatingFilter.MOVIE,
            ratingSort = RatingSort.HIGHEST,
            rated = listOf(
                libraryEntry(mediaId = 1, userRating = 3.0),
                libraryEntry(mediaId = 2, mediaType = "tv", userRating = 5.0),
                libraryEntry(mediaId = 3, userRating = 4.5),
            ),
        )

        assertThat(state.visibleRated.map { it.mediaId }).containsExactly(3L, 1L).inOrder()
    }

    @Test
    fun `visible rated sorts by recency by default`() {
        val state = LibraryUiState(
            rated = listOf(
                libraryEntry(mediaId = 1, userRating = 5.0, updatedAt = 10L),
                libraryEntry(mediaId = 2, userRating = 1.0, updatedAt = 30L),
            ),
        )

        assertThat(state.visibleRated.map { it.mediaId }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `delete and duplicate delegate to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onDeleteList(5)
        viewModel.onDuplicateList(6)

        assertThat(repository.deleted).containsExactly(5L)
        assertThat(repository.duplicated).containsExactly(6L)
    }
}
