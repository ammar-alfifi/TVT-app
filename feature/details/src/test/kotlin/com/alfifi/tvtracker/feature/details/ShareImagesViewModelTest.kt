package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class ShareImagesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeImageChoices()
    private val viewModel = ShareImagesViewModel(repository)

    @Test
    fun `load fills both kinds for the title`() = runTest(testDispatcher) {
        repository.postersResult = listOf(ImageChoice(url = "p1"))
        repository.backdropsResult = listOf(ImageChoice(url = "b1"))

        viewModel.load("tv", 42L)

        val state = viewModel.uiState.value
        assertThat(state.posters.map { it.url }).containsExactly("p1")
        assertThat(state.backdrops.map { it.url }).containsExactly("b1")
        assertThat(state.postersLoading).isFalse()
        assertThat(state.backdropsLoading).isFalse()
        assertThat(state.postersFailed).isFalse()
        assertThat(state.backdropsFailed).isFalse()
    }

    @Test
    fun `a failed kind does not blank the other`() = runTest(testDispatcher) {
        repository.postersResult = listOf(ImageChoice(url = "p1"))
        repository.backdropsFailure = IOException("offline")

        viewModel.load("tv", 42L)

        val state = viewModel.uiState.value
        assertThat(state.posters.map { it.url }).containsExactly("p1")
        assertThat(state.postersFailed).isFalse()
        assertThat(state.backdrops).isEmpty()
        assertThat(state.backdropsFailed).isTrue()
        assertThat(state.backdropsLoading).isFalse()
    }

    @Test
    fun `loading the same title again does not refetch but retry does`() = runTest(testDispatcher) {
        viewModel.load("tv", 42L)
        viewModel.load("tv", 42L)
        assertThat(repository.posterCalls).isEqualTo(1)

        viewModel.retry()
        assertThat(repository.posterCalls).isEqualTo(2)
        assertThat(repository.backdropCalls).isEqualTo(2)
    }

    private class FakeImageChoices : ImageChoicesRepository {

        var postersResult: List<ImageChoice> = emptyList()
        var backdropsResult: List<ImageChoice> = emptyList()
        var backdropsFailure: Throwable? = null
        var posterCalls = 0
        var backdropCalls = 0

        override suspend fun choices(item: ListItem): List<ImageChoice> = emptyList()

        override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> {
            posterCalls++
            return postersResult
        }

        override suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice> {
            backdropCalls++
            backdropsFailure?.let { throw it }
            return backdropsResult
        }
    }
}
