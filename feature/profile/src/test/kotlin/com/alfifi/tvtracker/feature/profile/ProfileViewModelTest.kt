package com.alfifi.tvtracker.feature.profile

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

    private val library = FakeLibraryRepository()
    private val profiles = FakeProfileRepository()

    private fun viewModel() = ProfileViewModel(library = library, profiles = profiles)

    @Test
    fun `loads the header, counters and badges`() = runTest(testDispatcher) {
        profiles.profile.value = UserProfile(name = "أمّار", imageUrl = "https://i")
        profiles.stats.value = ProfileStats(watched = 5, rated = 3, badges = 2)
        profiles.badges.value = listOf(unlockedBadge("watch_first_movie"))

        val state = viewModel().uiState.value

        assertThat(state.profile.name).isEqualTo("أمّار")
        assertThat(state.stats.watched).isEqualTo(5)
        assertThat(state.unlockedIds).containsExactly("watch_first_movie")
        assertThat(state.loading).isFalse()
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
    fun `tabs are the three fixed ones plus a tab per custom list`() = runTest(testDispatcher) {
        library.lists.value = listOf(customList(id = 7, name = "أفضل"), customList(id = 9, name = "قديم"))

        val tabs = viewModel().uiState.value.tabs

        assertThat(tabs.map { it.key })
            .containsExactly("rated", "watch-later", "lists", "custom-7", "custom-9").inOrder()
    }

    @Test
    fun `streams the rated and watchlist grids`() = runTest(testDispatcher) {
        library.rated.value = listOf(libraryEntry(mediaId = 1, userRating = 4.0))
        library.watchlist.value = listOf(libraryEntry(mediaId = 2))

        val state = viewModel().uiState.value

        assertThat(state.rated.map { it.mediaId }).containsExactly(1L)
        assertThat(state.watchlist.map { it.mediaId }).containsExactly(2L)
    }

    @Test
    fun `selecting a custom list tab loads its items`() = runTest(testDispatcher) {
        library.lists.value = listOf(customList(id = 7, name = "أفضل"))
        library.listItems.value = mapOf(7L to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onTabSelect(ProfileTab.CustomList(listId = 7, name = "أفضل"))

        assertThat(viewModel.uiState.value.listItems.map { it.itemKey }).containsExactly("movie:1")
        assertThat(viewModel.uiState.value.selectedListName).isEqualTo("أفضل")
    }

    @Test
    fun `leaving a custom list tab clears the items`() = runTest(testDispatcher) {
        library.listItems.value = mapOf(7L to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()
        viewModel.onTabSelect(ProfileTab.CustomList(listId = 7, name = "أفضل"))

        viewModel.onTabSelect(ProfileTab.Rated)

        assertThat(viewModel.uiState.value.listItems).isEmpty()
        assertThat(viewModel.uiState.value.selectedListName).isNull()
    }

    @Test
    fun `sorting reorders the rated grid`() = runTest(testDispatcher) {
        library.rated.value = listOf(
            libraryEntry(mediaId = 1, userRating = 2.0, updatedAt = 30L),
            libraryEntry(mediaId = 2, userRating = 5.0, updatedAt = 10L),
        )
        val viewModel = viewModel()

        assertThat(viewModel.uiState.value.visibleRated.map { it.mediaId })
            .containsExactly(1L, 2L).inOrder()

        viewModel.onSortSelect(ProfileSort.RATING)
        assertThat(viewModel.uiState.value.visibleRated.map { it.mediaId })
            .containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `sorting by title is alphabetical`() = runTest(testDispatcher) {
        library.rated.value = listOf(
            libraryEntry(mediaId = 1, title = "Beta"),
            libraryEntry(mediaId = 2, title = "Alpha"),
        )
        val viewModel = viewModel()

        viewModel.onSortSelect(ProfileSort.TITLE)

        assertThat(viewModel.uiState.value.visibleRated.map { it.title })
            .containsExactly("Alpha", "Beta").inOrder()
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

    @Test
    fun `unlock timestamps are indexed by badge id`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie", unlockedAt = 111L),
            unlockedBadge("cloud_sync", unlockedAt = 222L),
        )

        val state = viewModel().uiState.value

        assertThat(state.unlockedAt["watch_first_movie"]).isEqualTo(111L)
        assertThat(state.unlockedAt["cloud_sync"]).isEqualTo(222L)
        assertThat(state.unlockedAt["missing"]).isNull()
    }
}
