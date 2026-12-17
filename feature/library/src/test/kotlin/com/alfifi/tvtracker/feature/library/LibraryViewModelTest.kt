package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.testing.fake.FakeAppPreferencesSource
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()
    private val preferences = FakeContinueWatchingPreferences()
    private val appPreferences = FakeAppPreferencesSource()
    private val spoilerProtection = FakeSpoilerProtectionSource()

    private fun viewModel(
        backups: FakeCloudBackupRepository = FakeCloudBackupRepository(),
    ) = LibraryViewModel(
        repository,
        backups,
        preferences,
        appPreferences,
        spoilerProtection,
    )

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
    fun `one library write reaches the hub as one state`() = runTest(testDispatcher) {
        // عد2: every stream used to write `_uiState` on its own, so one write could repaint the hub
        // several times. The hub is one stream now: one write, one state.
        val viewModel = viewModel()
        val states = mutableListOf<LibraryUiState>()
        val job = launch(testDispatcher) { viewModel.uiState.collect { states += it } }
        states.clear()

        repository.stats.value = LibraryStats(rated = 1)
        advanceUntilIdle()

        assertThat(states).hasSize(1)
        assertThat(states.single().stats.rated).isEqualTo(1)
        job.cancel()
    }

    @Test
    fun `the pinned rows read their counts from the same live stats`() = runTest(testDispatcher) {
        repository.stats.value = LibraryStats(rated = 3, watched = 2, watchlist = 1)

        val state = viewModel().uiState.value

        assertThat(state.pinnedCount(PinnedListKind.WATCHLIST)).isEqualTo(1)
        assertThat(state.pinnedCount(PinnedListKind.WATCHED)).isEqualTo(2)
        assertThat(state.pinnedCount(PinnedListKind.RATED)).isEqualTo(3)
    }

    @Test
    fun `an empty library is only empty when every stream is empty`() = runTest(testDispatcher) {
        repository.stats.value = LibraryStats(watchlist = 1)

        assertThat(viewModel().uiState.value.isEmptyLibrary).isFalse()
    }

    @Test
    fun `streams the in-progress series rail`() = runTest(testDispatcher) {
        repository.continueWatching.value = listOf(
            ContinueWatchingShow(
                mediaId = 9,
                title = "Series",
                posterPath = "/p.jpg",
                watchedEpisodes = 3,
                lastSeason = 2,
                lastEpisode = 1,
                lastWatchedAt = 100L,
            ),
        )

        val state = viewModel().uiState.value

        assertThat(state.continueWatching.single().mediaId).isEqualTo(9L)
        assertThat(state.continueWatching.single().watchedEpisodes).isEqualTo(3)
    }

    @Test
    fun `a dismissed show leaves the rail until another episode is watched`() =
        runTest(testDispatcher) {
            val show = continueWatchingShow(watchedEpisodes = 3)
            repository.continueWatching.value = listOf(show)
            val viewModel = viewModel()

            viewModel.onContinueWatchingDismiss(show)

            assertThat(viewModel.uiState.value.continueWatching).isEmpty()

            repository.continueWatching.value = listOf(show.copy(watchedEpisodes = 4))

            assertThat(viewModel.uiState.value.continueWatching.map { it.mediaId })
                .containsExactly(9L)
        }

    @Test
    fun `undo brings a dismissed show back`() = runTest(testDispatcher) {
        val show = continueWatchingShow()
        repository.continueWatching.value = listOf(show)
        val viewModel = viewModel()

        viewModel.onContinueWatchingDismiss(show)
        viewModel.onContinueWatchingUndo(show.mediaId)

        assertThat(viewModel.uiState.value.continueWatching.map { it.mediaId })
            .containsExactly(9L)
    }

    @Test
    fun `the folded rail follows the stored preference`() = runTest(testDispatcher) {
        preferences.emitCollapsed(true)
        val viewModel = viewModel()

        assertThat(viewModel.uiState.value.continueWatchingCollapsed).isTrue()

        viewModel.onContinueWatchingToggle()

        assertThat(viewModel.uiState.value.continueWatchingCollapsed).isFalse()
        assertThat(preferences.collapseWrites).containsExactly(false)
    }

    @Test
    fun `delete delegates to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onDeleteList(5)

        assertThat(repository.deleted).containsExactly(5L)
    }

    @Test
    fun `the rail resolves spoiler protection per show over the global preference`() =
        runTest(testDispatcher) {
            repository.continueWatching.value = listOf(
                continueWatchingShow(mediaId = 9),
                continueWatchingShow(mediaId = 10),
            )
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            spoilerProtection.values.value = mapOf(10L to false)
            val viewModel = viewModel()

            assertThat(viewModel.uiState.value.spoilerProtectedIds).containsExactly(9L)
        }

    @Test
    fun `sharing a list passes its stable id and revoking reports success`() = runTest(testDispatcher) {
        val backups = FakeCloudBackupRepository().apply {
            listShareResult = CloudResult.Success("https://shownow.pages.dev/?cloudProfile=a&token=t")
            revokeListResult = CloudResult.Success(Unit)
        }
        repository.lists.value = listOf(customList(id = 5, name = "My list", itemCount = 1))
        val viewModel = viewModel(backups)

        viewModel.onShareList(repository.lists.value.single())
        assertThat(backups.lastListShareId).isEqualTo("app-5")
        assertThat(viewModel.uiState.value.shareLiveLink).isNotNull()

        viewModel.onRevokeShareLink()
        assertThat(backups.lastRevokeListId).isEqualTo("app-5")
        assertThat(viewModel.uiState.value.shareRevoked).isTrue()
        assertThat(viewModel.uiState.value.shareLiveLink).isNull()
    }
}

private fun continueWatchingShow(
    mediaId: Long = 9,
    watchedEpisodes: Int = 3,
) = ContinueWatchingShow(
    mediaId = mediaId,
    title = "Series",
    posterPath = "/p.jpg",
    watchedEpisodes = watchedEpisodes,
    lastSeason = 1,
    lastEpisode = watchedEpisodes,
    lastWatchedAt = 100L,
)

private class FakeSpoilerProtectionSource : SpoilerProtectionSource {

    val values = MutableStateFlow<Map<Long, Boolean>>(emptyMap())

    override val overrides: Flow<Map<Long, Boolean>> = values
}
