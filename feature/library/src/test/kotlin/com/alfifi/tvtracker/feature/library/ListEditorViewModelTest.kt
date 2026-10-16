package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListEditorViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()

    @Test
    fun `create mode starts with an empty form`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)

        viewModel.load(null)

        val state = viewModel.uiState.value
        assertThat(state.listId).isNull()
        assertThat(state.name).isEmpty()
        assertThat(state.loaded).isTrue()
    }

    @Test
    fun `edit mode fills the form from the stored list`() = runTest(testDispatcher) {
        repository.lists.value = listOf(
            customList(id = 4, name = "قائمتي").copy(description = "وصف", coverUrl = "https://cover"),
        )
        val viewModel = ListEditorViewModel(repository)

        viewModel.load(4)

        val state = viewModel.uiState.value
        assertThat(state.name).isEqualTo("قائمتي")
        assertThat(state.description).isEqualTo("وصف")
        assertThat(state.coverUrl).isEqualTo("https://cover")
    }

    @Test
    fun `saving without a name reports an error and writes nothing`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(null)

        viewModel.onSave()

        assertThat(viewModel.uiState.value.nameError).isTrue()
        assertThat(viewModel.uiState.value.saved).isFalse()
        assertThat(repository.created).isEmpty()
    }

    @Test
    fun `saving a new list creates it`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(null)
        viewModel.onNameChange("أفضل 2026")
        viewModel.onDescriptionChange("وصف")
        viewModel.onCoverChange("https://cover")

        viewModel.onSave()

        assertThat(repository.created.single()).isEqualTo(Triple("أفضل 2026", "وصف", "https://cover"))
        assertThat(viewModel.uiState.value.saved).isTrue()
    }

    @Test
    fun `saving an existing list updates it`() = runTest(testDispatcher) {
        repository.lists.value = listOf(customList(id = 4, name = "قديم"))
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(4)

        viewModel.onNameChange("جديد")
        viewModel.onSave()

        assertThat(repository.updated).containsExactly(4L)
        assertThat(repository.created).isEmpty()
    }

    @Test
    fun `typing a name clears the validation error`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(null)
        viewModel.onSave()

        viewModel.onNameChange("A")

        assertThat(viewModel.uiState.value.nameError).isFalse()
    }

    @Test
    fun `a new list starts with every field visible`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)

        viewModel.load(null)

        assertThat(viewModel.uiState.value.fields).containsExactlyElementsIn(ListField.DEFAULT)
    }

    @Test
    fun `toggling a field off removes it and the last one cannot be removed`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(null)

        viewModel.onToggleField(ListField.IMAGE)

        assertThat(viewModel.uiState.value.fields).doesNotContain(ListField.IMAGE)

        ListField.entries.forEach { viewModel.onToggleField(it) }

        assertThat(viewModel.uiState.value.fields).hasSize(1)
    }

    @Test
    fun `saving persists the chosen fields`() = runTest(testDispatcher) {
        val viewModel = ListEditorViewModel(repository)
        viewModel.load(null)
        viewModel.onNameChange("L")
        viewModel.onToggleField(ListField.RATING)

        viewModel.onSave()

        assertThat(repository.fieldUpdates.single().second).doesNotContain(ListField.RATING)
    }
}
