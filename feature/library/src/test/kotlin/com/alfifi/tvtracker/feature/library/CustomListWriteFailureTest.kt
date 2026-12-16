package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * The list screen's unguarded writes against a Room that refuses: removing a row, deleting the
 * selection, the undo that puts them back, and the order/filter the list saves about itself. A
 * refused write must be announced («فشل الحفظ»), keep the screen's state, and — for the undo —
 * keep the removal recoverable instead of eating the only copy of the rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomListWriteFailureTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()
    private val smartLists = FakeSmartListRepository()

    private fun viewModel(): CustomListDetailViewModel {
        val viewModel = CustomListDetailViewModel(
            repository,
            smartLists,
            FakeListEnrichmentRepository(),
            FakeWebExportRepository(),
            FakeMediaDetailsRepository(),
            FakeContext(),
            FakeCloudBackupRepository(),
        )
        viewModel.load(LIST_ID)
        return viewModel
    }

    @Test
    fun `a failed removal is announced and the row stays on screen`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        repository.failRemoveItems = true
        val viewModel = viewModel()
        val item = viewModel.uiState.value.items.single()

        viewModel.onRemove(item)

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        // Room refused, so the row is still exactly what the fake still holds.
        assertThat(viewModel.uiState.value.items)
            .containsExactlyElementsIn(repository.listItems.value.getValue(LIST_ID))
        assertThat(viewModel.uiState.value.pendingUndo).isNull()
    }

    @Test
    fun `a failed batch removal is announced and the selection stays`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(
            LIST_ID to listOf(libraryItem(1, position = 0), libraryItem(2, position = 1)),
        )
        repository.failRemoveItems = true
        val viewModel = viewModel()
        val keys = viewModel.uiState.value.items.map { it.itemKey }.toSet()
        viewModel.onSelectAll(keys)

        viewModel.onDeleteSelected()

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        // Nothing was deleted and nothing was picked off: the mode stands as the user left it.
        assertThat(viewModel.uiState.value.selectedKeys).isEqualTo(keys)
        assertThat(viewModel.uiState.value.selectionMode).isTrue()
        assertThat(viewModel.uiState.value.items)
            .containsExactlyElementsIn(repository.listItems.value.getValue(LIST_ID))
        assertThat(viewModel.uiState.value.pendingUndo).isNull()
    }

    @Test
    fun `a failed undo puts the removal back up for a retry`() = runTest(testDispatcher) {
        repository.listItems.value = mapOf(LIST_ID to listOf(libraryItem(1, position = 0)))
        val viewModel = viewModel()
        viewModel.onRemove(viewModel.uiState.value.items.single())
        assertThat(viewModel.uiState.value.pendingUndo).isNotNull()
        repository.failRestoreItems = true

        viewModel.onUndoRemoval()

        // The undo window reopens instead of eating the only copy of the rows.
        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        assertThat(viewModel.uiState.value.pendingUndo?.count).isEqualTo(repository.removed.size)
        assertThat(repository.restored).isEmpty()

        // With the store back, the retried undo puts the rows where they were.
        repository.failRestoreItems = false
        viewModel.onUndoRemoval()

        assertThat(viewModel.uiState.value.pendingUndo).isNull()
        assertThat(repository.restored).hasSize(1)
    }

    @Test
    fun `a failed order change is announced`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "قائمة"))
        repository.failViewUpdates = true
        val viewModel = viewModel()

        viewModel.onSortModeChange(ListSortMode.RATING)

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        assertThat(repository.viewUpdates).isEmpty()
    }

    @Test
    fun `a failed filter change is announced`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = LIST_ID, name = "قائمة"))
        repository.failViewUpdates = true
        val viewModel = viewModel()

        viewModel.onTypeFilterChange(ListTypeFilter.TV)

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        assertThat(repository.viewUpdates).isEmpty()
    }

    @Test
    fun `a failed smart hide is announced instead of looking hidden`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.page.value = SmartListPage(listOf(libraryItem(5, position = 0)), 1, null)
        smartLists.failHide = true
        val viewModel = viewModel()

        viewModel.onHideItem(viewModel.uiState.value.items.single())

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        assertThat(smartLists.hidden).isEmpty()
    }

    @Test
    fun `a failed restore of hidden works is announced`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = LIST_ID, name = "ذكية").copy(kind = CustomListKind.Smart(SmartListDefinition.ALL)),
        )
        smartLists.failRestore = true
        val viewModel = viewModel()

        viewModel.onRestoreEveryTarget()

        assertThat(viewModel.uiState.value.feedback).isEqualTo(CustomListFeedback.WriteFailed)
        assertThat(smartLists.restoreCalls).isEqualTo(0)
    }

    private companion object {
        const val LIST_ID = 11L
    }
}
