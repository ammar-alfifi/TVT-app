package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The editor never shows a count that belongs to a different definition. */
@OptIn(ExperimentalCoroutinesApi::class)
class SmartListEditorViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val smartLists = FakeSmartListRepository()

    private fun viewModel() = SmartListEditorViewModel(library, smartLists) { "اسم" }

    @Test
    fun `the count follows a changed rule and the query sees it`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)

        smartLists.preview.value = SmartListPreview(2, null)
        viewModel.onScopeSelect(SmartListScope.SERIES)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.matchCount).isEqualTo(2)
        assertThat(smartLists.previews.last().first.scope).isEqualTo(SmartListScope.SERIES)
    }

    @Test
    fun `an episode list drops the rules it cannot honour`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "8")
        viewModel.onStatusSelect(SmartListPersonalStatus.WATCHLIST)
        advanceUntilIdle()

        viewModel.onScopeSelect(SmartListScope.EPISODES)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.minImdb).isEmpty()
        assertThat(state.status).isEqualTo(SmartListPersonalStatus.ANY)
        assertThat(state.definition.conditions.minImdbRating).isNull()
        assertThat(state.definition.scope).isEqualTo(SmartListScope.EPISODES)
        assertThat(state.definition.isValid).isTrue()
        assertThat(smartLists.previews.last().first.scope).isEqualTo(SmartListScope.EPISODES)
    }

    @Test
    fun `a year typed in arabic-indic digits is read, not rejected`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)

        viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "٢٠٠٠")
        viewModel.onNumberChange(SmartRuleField.YEAR_TO, "٢٠٢٠")
        viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "٨٫٥")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.yearFrom).isEqualTo("2000")
        assertThat(state.yearTo).isEqualTo("2020")
        assertThat(state.minImdb).isEqualTo("8.5")
        assertThat(state.yearError).isFalse()
        assertThat(state.ratingError).isFalse()
        assertThat(state.canSave).isTrue()
        assertThat(state.definition.conditions.yearFrom).isEqualTo(2000)
        assertThat(state.definition.conditions.minImdbRating).isEqualTo(8.5)
    }

    @Test
    fun `an invalid range blocks the save and clears the old count`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)

        viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "2020")
        viewModel.onNumberChange(SmartRuleField.YEAR_TO, "2000")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.canSave).isFalse()
        assertThat(state.yearError).isTrue()
        assertThat(state.matchCount).isNull()
        assertThat(state.definition.isValid).isFalse()
    }

    @Test
    fun `a name change alone does not run the match query again`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        val requests = smartLists.previews.size

        viewModel.onNameChange("اسم اختبار")
        advanceUntilIdle()

        assertThat(smartLists.previews).hasSize(requests)
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)
    }
}
