package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import timber.log.Timber
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class BadgeWatcherViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()

    @Test
    fun `checks badges once on start and again on every change`() = runTest(testDispatcher) {
        BadgeWatcherViewModel(profiles)

        assertThat(profiles.checkCount.value).isEqualTo(1)

        profiles.badgeStats.value = BadgeStats(moviesWatched = 1)
        assertThat(profiles.checkCount.value).isEqualTo(2)
    }

    @Test
    fun `identical stats do not trigger a second check`() = runTest(testDispatcher) {
        BadgeWatcherViewModel(profiles)
        val duplicate = BadgeStats(moviesWatched = 1)
        profiles.badgeStats.value = duplicate

        profiles.badgeStats.value = duplicate.copy()

        assertThat(profiles.checkCount.value).isEqualTo(2)
    }

    @Test
    fun `emits the newly earned badges`() = runTest(testDispatcher) {
        val viewModel = BadgeWatcherViewModel(profiles)
        val received = mutableListOf<BadgeDefinition>()
        val job = launch(testDispatcher) { viewModel.unlocked.collect { received += it } }

        profiles.earned = listOf(requireBadge("first_like"), requireBadge("first_list"))
        profiles.badgeStats.value = BadgeStats(totalLikes = 1, customLists = 1)

        assertThat(received.map { it.id }).containsExactly("first_like", "first_list").inOrder()
        job.cancel()
    }

    @Test
    fun `a broken badge stats stream is reported instead of escaping the scope`() = runTest(testDispatcher) {
        val warnings = RecordingTree()
        Timber.plant(warnings)
        try {
            profiles.badgeStatsFailure = IOException("datastore")
            BadgeWatcherViewModel(profiles)
            runCurrent()

            assertThat(warnings.messages.any { it.contains("badge stats") }).isTrue()
        } finally {
            Timber.uproot(warnings)
        }
    }

    @Test
    fun `emits nothing when no badge is earned`() = runTest(testDispatcher) {
        val viewModel = BadgeWatcherViewModel(profiles)
        val received = mutableListOf<BadgeDefinition>()
        val job = launch(testDispatcher) { viewModel.unlocked.collect { received += it } }

        profiles.earned = emptyList()
        profiles.badgeStats.value = BadgeStats(moviesWatched = 2)

        assertThat(received).isEmpty()
        job.cancel()
    }

    private fun requireBadge(id: String): BadgeDefinition =
        BadgesCatalog.byId(id) ?: error("missing badge $id")
}

private class RecordingTree : Timber.Tree() {
    val messages = mutableListOf<String>()

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        messages += message
    }
}
