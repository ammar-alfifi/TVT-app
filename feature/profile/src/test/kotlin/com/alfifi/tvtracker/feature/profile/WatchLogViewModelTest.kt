package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchLogViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLogRepository()

    private fun viewModel() = WatchLogViewModel(repository)

    private fun entry(
        mediaId: Long,
        mediaType: String = "movie",
        season: Int? = null,
        episode: Int? = null,
        genreIds: List<Int> = emptyList(),
        originCountries: List<String> = emptyList(),
        originalLanguage: String? = null,
    ) = WatchLogEntry(
        mediaId = mediaId,
        mediaType = mediaType,
        title = "Title $mediaId",
        posterPath = null,
        season = season,
        episode = episode,
        watchedAt = 100L,
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    )

    @Test
    fun `streams the log newest first`() = runTest(testDispatcher) {
        repository.log.value = listOf(entry(1), entry(2))

        val state = viewModel().uiState.value

        assertThat(state.entries.map { it.mediaId }).containsExactly(1L, 2L).inOrder()
        assertThat(state.loading).isFalse()
    }

    @Test
    fun `the filter narrows the visible log without touching the stream`() =
        runTest(testDispatcher) {
            repository.log.value = listOf(
                entry(1),
                entry(2, mediaType = "tv"),
                entry(2, mediaType = "tv", season = 1, episode = 3),
            )
            val viewModel = viewModel()

            viewModel.onFilterSelect(WatchLogFilter.MOVIES)
            assertThat(viewModel.uiState.value.visible.single().mediaId).isEqualTo(1L)

            viewModel.onFilterSelect(WatchLogFilter.SERIES)
            assertThat(viewModel.uiState.value.visible.single().mediaId).isEqualTo(2L)

            viewModel.onFilterSelect(WatchLogFilter.EPISODES)
            assertThat(viewModel.uiState.value.visible.single().isEpisode).isTrue()

            assertThat(viewModel.uiState.value.entries).hasSize(3)
        }

    @Test
    fun `anime is its own watch log filter and films stay films`() = runTest(testDispatcher) {
        repository.log.value = listOf(
            entry(1),
            entry(2, mediaType = "tv"),
            entry(
                3,
                mediaType = "tv",
                genreIds = listOf(16),
                originCountries = listOf("JP"),
                originalLanguage = "ja",
            ),
            entry(
                4,
                mediaType = "movie",
                genreIds = listOf(16),
                originCountries = listOf("JP"),
                originalLanguage = "ja",
            ),
        )
        val viewModel = viewModel()

        viewModel.onFilterSelect(WatchLogFilter.ANIME)
        assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(3L)

        viewModel.onFilterSelect(WatchLogFilter.SERIES)
        assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(2L)

        viewModel.onFilterSelect(WatchLogFilter.MOVIES)
        assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(1L, 4L).inOrder()
    }

    @Test
    fun `changing a date moves the viewing in the repository`() = runTest(testDispatcher) {
        val target = entry(7)
        val viewModel = viewModel()

        viewModel.onDateChange(target, 500L)

        assertThat(repository.dateWrites).containsExactly(target to 500L)
    }

    @Test
    fun `removing an entry delegates to the repository`() = runTest(testDispatcher) {
        val target = entry(8)
        val viewModel = viewModel()

        viewModel.onRemove(target)

        assertThat(repository.removals).containsExactly(target)
    }

    @Test
    fun `undoing a date change restores the date the viewing had`() = runTest(testDispatcher) {
        val target = entry(7) // watchedAt = 100L
        val viewModel = viewModel()
        val events = mutableListOf<WatchLogViewModel.DateChangeEvent>()
        val collector = launch { viewModel.events.collect { events += it } }

        viewModel.onDateChange(target, 500L)

        val event = events.single()
        assertThat(event.entry).isEqualTo(target)
        assertThat(event.previousWatchedAt).isEqualTo(100L)

        viewModel.onUndoDateChange(event.entry, event.previousWatchedAt)

        assertThat(repository.dateWrites.last()).isEqualTo(target to 100L)
        collector.cancel()
    }

    @Test
    fun `undoing a removal restores the watched flag and date in one write`() =
        runTest(testDispatcher) {
            val target = entry(9)
            val viewModel = viewModel()
            val events = mutableListOf<WatchLogViewModel.RemovalEvent>()
            val collector = launch { viewModel.removalEvents.collect { events += it } }

            viewModel.onRemove(target)

            val event = events.single()
            assertThat(event.entry).isEqualTo(target)
            assertThat(event.previousWatchedAt).isEqualTo(100L)

            viewModel.onUndoRemove(event.entry, event.previousWatchedAt)

            assertThat(repository.removals).containsExactly(target)
            assertThat(repository.dateWrites.last()).isEqualTo(target to 100L)
            collector.cancel()
        }

    @Test
    fun `a series removal offers no undo the existing call cannot complete`() =
        runTest(testDispatcher) {
            val series = entry(10, mediaType = "tv")
            val viewModel = viewModel()
            val events = mutableListOf<WatchLogViewModel.RemovalEvent>()
            val collector = launch { viewModel.removalEvents.collect { events += it } }

            viewModel.onRemove(series)

            assertThat(events).isEmpty()
            collector.cancel()
        }
}
