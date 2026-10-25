package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()
    private val accounts = FakeCloudAccountRepository()

    private fun viewModel() = ProfileViewModel(profiles = profiles, accounts = accounts)

    @Test
    fun `loads the header, counters, badges and dashboard`() = runTest(testDispatcher) {
        profiles.profile.value = UserProfile(name = "أمّار", imageUrl = "https://i")
        profiles.stats.value = ProfileStats(watched = 5, rated = 3, badges = 2)
        profiles.badges.value = listOf(unlockedBadge("watch_first_movie"))
        profiles.dashboard.value = ProfileDashboard(watchMinutes = 150)

        val state = viewModel().uiState.value

        assertThat(state.profile.name).isEqualTo("أمّار")
        assertThat(state.stats.watched).isEqualTo(5)
        assertThat(state.unlockedIds).containsExactly("watch_first_movie")
        assertThat(state.dashboard.watchHours).isEqualTo(2.5)
        assertThat(state.dashboardLoaded).isTrue()
    }

    @Test
    fun `points and level derive from the unlocked badges`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie"),
            unlockedBadge("cloud_sync"),
        )

        val state = viewModel().uiState.value

        assertThat(state.points).isEqualTo(60)
        assertThat(state.level.name).isEqualTo("هاوي")
    }

    @Test
    fun `recent badges are newest first and capped`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie", unlockedAt = 10L),
            unlockedBadge("cloud_sync", unlockedAt = 40L),
            unlockedBadge("first_rating", unlockedAt = 30L),
            unlockedBadge("rating_25", unlockedAt = 20L),
            unlockedBadge("first_list", unlockedAt = 50L),
        )

        val recent = viewModel().uiState.value.recentBadges

        assertThat(recent.map { it.badgeId })
            .containsExactly("first_list", "cloud_sync", "first_rating", "rating_25").inOrder()
    }

    @Test
    fun `saving the profile delegates to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onSaveProfile(name = "B", imageUrl = "https://i", coverUrl = "")

        assertThat(profiles.saved).containsExactly(Triple("B", "https://i", ""))
    }

    @Test
    fun `shareLink delegates to the repository`() = runTest(testDispatcher) {
        profiles.link = "tvt://profile?data=xyz"

        assertThat(viewModel().shareLink()).isEqualTo("tvt://profile?data=xyz")
    }
}
