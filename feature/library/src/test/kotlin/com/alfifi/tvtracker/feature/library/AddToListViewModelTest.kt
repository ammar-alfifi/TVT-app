package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddToListViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()

    private fun viewModel(): AddToListViewModel {
        val viewModel = AddToListViewModel(repository)
        viewModel.load(mediaSummary(mediaId = 42))
        return viewModel
    }

    @Test
    fun `load binds the target and the current memberships`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = 1), customList(id = 2))
        repository.memberships.value = setOf(2L)

        val state = viewModel().uiState.value

        assertThat(state.target?.mediaId).isEqualTo(42L)
        assertThat(state.lists.map { it.id }).containsExactly(1L, 2L).inOrder()
        assertThat(state.memberListIds).containsExactly(2L)
    }

    @Test
    fun `toggling a list the title is not in adds it`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onToggleMembership(3L)

        assertThat(repository.added).containsExactly(3L to "movie:42")
        assertThat(repository.removed).isEmpty()
    }

    @Test
    fun `toggling a list the title is in removes it`() = runTest(testDispatcher) {
        repository.memberships.value = setOf(3L)
        val viewModel = viewModel()

        viewModel.onToggleMembership(3L)

        assertThat(repository.removed).containsExactly(3L to "movie:42")
        assertThat(repository.added).isEmpty()
    }

    @Test
    fun `creating a list inline adds the title to it`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onNewListNameChange("  قائمة جديدة  ")
        viewModel.onCreateAndAdd()

        assertThat(repository.created.single()).isEqualTo(Triple("قائمة جديدة", null, null))
        assertThat(repository.added.single()).isEqualTo(100L to "movie:42")
        assertThat(viewModel.uiState.value.newListName).isEmpty()
    }

    @Test
    fun `creating with a blank name does nothing`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onNewListNameChange("   ")
        viewModel.onCreateAndAdd()

        assertThat(repository.created).isEmpty()
        assertThat(repository.added).isEmpty()
    }
}
