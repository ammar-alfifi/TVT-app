package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * The live match count of the rule editor. It must follow the rules the screen holds, not the name
 * the user types and not the rules a previous list had.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SmartListEditorViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeLibraryRepository()

    @Test
    fun `the count follows a changed rule and the query sees it`() = runTest(testDispatcher) {
        val viewModel = SmartListEditorViewModel(repository, { "اسم" })
        viewModel.load(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)

        repository.previewCount.value = 2
        viewModel.onMediaTypeSelect(SmartListRules.MEDIA_TYPE_TV)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.matchCount).isEqualTo(2)
        assertThat(repository.previewRequests.last().mediaType)
            .isEqualTo(SmartListRules.MEDIA_TYPE_TV)
    }

    @Test
    fun `an episode list drops the rules it cannot honour`() = runTest(testDispatcher) {
        val viewModel = SmartListEditorViewModel(repository, { "اسم" })
        viewModel.load(null)
        viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "8")
        viewModel.onStatusSelect(SmartListStatus.WATCHLIST)
        advanceUntilIdle()

        viewModel.onMediaTypeSelect(SmartListRules.MEDIA_TYPE_EPISODE)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.minImdb).isEmpty()
        assertThat(state.status).isEqualTo(SmartListStatus.ANY)
        assertThat(state.rules.minImdbRating).isNull()
        assertThat(state.rules.mediaType).isEqualTo(SmartListRules.MEDIA_TYPE_EPISODE)
        assertThat(repository.previewRequests.last().mediaType)
            .isEqualTo(SmartListRules.MEDIA_TYPE_EPISODE)
    }

    @Test
    fun `a year typed in arabic-indic digits is read, not rejected`() = runTest(testDispatcher) {
        val viewModel = SmartListEditorViewModel(repository, { "اسم" })
        viewModel.load(null)

        // An Arabic keyboard types ٢٠٠٠; it used to sit in the box as unreadable text while the
        // form said the year was out of range.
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
        assertThat(state.rules.yearRange).isEqualTo(2000..2020)
        assertThat(state.rules.minImdbRating).isEqualTo(8.5)
    }

    @Test
    fun `a name change alone does not run the match query again`() = runTest(testDispatcher) {
        val viewModel = SmartListEditorViewModel(repository, { "اسم" })
        viewModel.load(null)
        advanceUntilIdle()
        val requests = repository.previewRequests.size

        viewModel.onNameChange("اسم اختبار")
        advanceUntilIdle()

        assertThat(repository.previewRequests).hasSize(requests)
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)
    }
}
