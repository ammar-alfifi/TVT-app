package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomListDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()

    private fun viewModel(): CustomListDetailViewModel {
        val viewModel = CustomListDetailViewModel(repository)
        viewModel.load(LIST_ID)
        return viewModel
    }

    @Test
    fun `load observes the list and its items`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "A", itemCount = 2))
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )

        val state = viewModel().uiState.value

        assertThat(state.list?.name).isEqualTo("A")
        assertThat(state.items.map { it.itemKey }).containsExactly("movie:1", "movie:2").inOrder()
        assertThat(state.loading).isFalse()
    }

    @Test
    fun `moving an item reorders optimistically and persists the new order`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(1, position = 0),
                libraryItem(2, position = 1),
                libraryItem(3, position = 2),
            ),
        )
        val viewModel = viewModel()

        viewModel.onMove(from = 0, to = 2)

        assertThat(viewModel.uiState.value.items.map { it.itemKey })
            .containsExactly("movie:2", "movie:3", "movie:1").inOrder()
        assertThat(repository.reordered.single().first).isEqualTo(LIST_ID)
        assertThat(repository.reordered.single().second)
            .containsExactly("movie:2", "movie:3", "movie:1").inOrder()
    }

    @Test
    fun `a move with an out of range source is ignored`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onMove(from = 9, to = 0)

        assertThat(repository.reordered).isEmpty()
    }

    @Test
    fun `a move that lands on the same index is ignored`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()

        viewModel.onMove(from = 0, to = 0)

        assertThat(repository.reordered).isEmpty()
    }

    @Test
    fun `remove delegates to the repository`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(7, position = 0)))
        val viewModel = viewModel()

        viewModel.onRemove(libraryItem(7, position = 0))

        assertThat(repository.removed).containsExactly(LIST_ID to "movie:7")
    }

    @Test
    fun `export stores the snapshot and can be dismissed`() = runTest(testDispatcher) {
        repository.exportResult = CustomListExport("A", null, emptyList(), 1L)
        val viewModel = viewModel()

        viewModel.onExport()

        assertThat(repository.exported).containsExactly(LIST_ID)
        assertThat(viewModel.uiState.value.export?.listName).isEqualTo("A")

        viewModel.onExportDismiss()

        assertThat(viewModel.uiState.value.export).isNull()
    }

    private companion object {
        const val LIST_ID = 7L
    }
}
