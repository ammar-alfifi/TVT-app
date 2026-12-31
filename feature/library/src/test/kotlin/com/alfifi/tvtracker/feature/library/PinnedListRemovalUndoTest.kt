package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PinnedListRemovalUndoTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val details = FakeMediaDetailsRepository()
    private val preferences = FakePinnedListPreferences()

    private fun viewModel() = PinnedListDetailViewModel(library, details, preferences)

    @Test
    fun `removing from the watchlist clears its flag and offers the row back`() =
        runTest(testDispatcher) {
            val entry = libraryEntry(mediaId = 5, isInWatchlist = true)
            library.watchlist.value = listOf(entry)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.WATCHLIST)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onRemove(entry)

            assertThat(details.watchlistWrites.single().first.mediaId).isEqualTo(5L)
            assertThat(details.watchlistWrites.single().second).isFalse()
            assertThat(events).containsExactly(
                PinnedListWriteEvent.Removed(entry, PinnedListKind.WATCHLIST),
            )
            assertThat(viewModel.uiState.value.feedback).isNull()
            collector.cancel()
        }

    @Test
    fun `undoing a removed watchlist row puts its flag back`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 5, isInWatchlist = true)
        library.watchlist.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)
        val events = mutableListOf<PinnedListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
        viewModel.onRemove(entry)
        advanceUntilIdle()

        viewModel.onUndoRemove(events.single() as PinnedListWriteEvent.Removed)

        assertThat(details.watchlistWrites.map { it.second }).containsExactly(false, true).inOrder()
        collector.cancel()
    }

    @Test
    fun `removing from watched clears the watched flag`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 6, isWatched = true)
        library.watched.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHED)

        viewModel.onRemove(entry)

        assertThat(details.watchedWrites.single().first.mediaId).isEqualTo(6L)
        assertThat(details.watchedWrites.single().second).isFalse()
    }

    @Test
    fun `undoing a removed watched row restores its original watch date`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 6, isWatched = true, watchedAt = 1_234L)
        library.watched.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHED)
        val events = mutableListOf<PinnedListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
        viewModel.onRemove(entry)
        advanceUntilIdle()

        viewModel.onUndoRemove(events.single() as PinnedListWriteEvent.Removed)

        assertThat(details.watchedWrites.map { it.third }).containsExactly(null, 1_234L).inOrder()
        assertThat(details.watchedWrites.map { it.second }).containsExactly(false, true).inOrder()
        collector.cancel()
    }

    @Test
    fun `removing from rated clears the rating only`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 7, userRating = 8.0)
        library.rated.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED)

        viewModel.onRemove(entry)

        assertThat(details.ratings.single().first.mediaId).isEqualTo(7L)
        assertThat(details.ratings.single().second).isNull()
        assertThat(details.watchedWrites).isEmpty()
    }

    @Test
    fun `undoing a removed rating writes the score back`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 7, userRating = 8.0)
        library.rated.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED)
        val events = mutableListOf<PinnedListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }
        viewModel.onRemove(entry)
        advanceUntilIdle()

        viewModel.onUndoRemove(events.single() as PinnedListWriteEvent.Removed)

        assertThat(details.ratings.map { it.second }).containsExactly(null, 8.0).inOrder()
        collector.cancel()
    }

    @Test
    fun `a failed removal reports the failure instead of announcing it removed`() =
        runTest(testDispatcher) {
            val entry = libraryEntry(mediaId = 7, userRating = 8.0)
            library.rated.value = listOf(entry)
            details.failWrites = true
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED)

            viewModel.onRemove(entry)

            assertThat(details.ratings).isEmpty()
            assertThat(viewModel.uiState.value.feedback)
                .isEqualTo(PinnedListFeedback.WriteFailed)
        }

    @Test
    fun `clearing an episode rating keeps its like and review and offers the score back`() =
        runTest(testDispatcher) {
            val episode = ratedEpisode(rating = 7.0, isLiked = true, review = "kept")
            library.ratedEpisodes.value = listOf(episode)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onRemoveEpisode(episode)

            val write = details.episodeFeedback.single()
            assertThat(write.rating).isNull()
            assertThat(write.isLiked).isTrue()
            assertThat(write.review).isEqualTo("kept")
            assertThat(events).containsExactly(PinnedListWriteEvent.EpisodeRemoved(episode))

            viewModel.onUndoRemoveEpisode(events.single() as PinnedListWriteEvent.EpisodeRemoved)

            assertThat(details.episodeFeedback.map { it.rating })
                .containsExactly(null, 7.0).inOrder()
            collector.cancel()
        }
}
