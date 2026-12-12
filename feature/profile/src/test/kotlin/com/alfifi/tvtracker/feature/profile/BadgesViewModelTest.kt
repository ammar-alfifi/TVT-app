package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BadgesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()

    @Test
    fun `defaults to the whole catalog`() = runTest(testDispatcher) {
        val state = BadgesViewModel(profiles).uiState.value

        assertThat(state.category).isNull()
        assertThat(state.visible).hasSize(24)
        assertThat(state.totalCount).isEqualTo(24)
        assertThat(state.unlockedCount).isEqualTo(0)
    }

    @Test
    fun `points and level follow the unlock ledger`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_100_movies"),
            unlockedBadge("cloud_sync"),
        )

        val state = BadgesViewModel(profiles).uiState.value

        assertThat(state.points).isEqualTo(150)
        assertThat(state.level.id).isEqualTo("pro")
        assertThat(state.unlockedCount).isEqualTo(2)
    }

    @Test
    fun `duplicate and unknown unlocks score and count once`() = runTest(testDispatcher) {
        // A repeated row or a badge from a newer catalog must not inflate the hero: points
        // and the count both follow the known, distinct unlocks.
        profiles.badges.value = listOf(
            unlockedBadge("watch_100_movies"),
            unlockedBadge("watch_100_movies"),
            unlockedBadge("badge_from_a_newer_catalog"),
            unlockedBadge("cloud_sync"),
        )

        val state = BadgesViewModel(profiles).uiState.value

        assertThat(state.points).isEqualTo(150)
        assertThat(state.level.id).isEqualTo("pro")
        assertThat(state.unlockedCount).isEqualTo(2)
    }

    @Test
    fun `selecting a category filters the grid`() = runTest(testDispatcher) {
        val viewModel = BadgesViewModel(profiles)

        viewModel.onCategorySelect(BadgeCategory.LISTS)

        val state = viewModel.uiState.value
        assertThat(state.category).isEqualTo(BadgeCategory.LISTS)
        assertThat(state.visible).hasSize(4)
        assertThat(state.visible.map { it.category }.distinct())
            .containsExactly(BadgeCategory.LISTS)
    }

    @Test
    fun `unlockedAt resolves only unlocked badges`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(unlockedBadge("first_like", unlockedAt = 999L))

        val state = BadgesViewModel(profiles).uiState.value

        assertThat(state.unlockedAt("first_like")).isEqualTo(999L)
        assertThat(state.unlockedAt("like_25")).isNull()
    }

    @Test
    fun `switching back to all restores the full catalog`() = runTest(testDispatcher) {
        val viewModel = BadgesViewModel(profiles)
        viewModel.onCategorySelect(BadgeCategory.SPECIAL)

        viewModel.onCategorySelect(null)

        assertThat(viewModel.uiState.value.visible).hasSize(24)
    }
}
