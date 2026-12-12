package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** A network failure that used to read as «لا توجد صور إضافية», with no way to try again. */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemImageChoicesRetryTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(dispatcher)

    private val fake = FakeImageChoicesRepository()

    private fun item() = ListItem(
        itemKey = "movie-1",
        itemType = ListItemType.MOVIE,
        title = "عنوان",
        subtitle = null,
        workTitle = null,
        imagePath = null,
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = 0,
    )

    @Test
    fun `fetch failure is reported instead of no extra pictures`() = runTest(dispatcher) {
        fake.failing = true
        val viewModel = ItemImageViewModel(fake)

        viewModel.load(item())
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.failed).isTrue()
        assertThat(state.choices).isEmpty()
        assertThat(state.loading).isFalse()
        assertThat(fake.callCount).isEqualTo(1)
    }

    @Test
    fun `retry refetches the same item and clears the failure`() = runTest(dispatcher) {
        fake.failing = true
        val viewModel = ItemImageViewModel(fake)
        viewModel.load(item())
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.failed).isTrue()

        fake.failing = false
        fake.options += ImageChoice(url = "https://example.test/poster.jpg")
        viewModel.retry(item())
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.failed).isFalse()
        assertThat(state.choices.map { it.url }).containsExactly("https://example.test/poster.jpg")
        // The second call proves the loadedKey guard did not swallow the retry.
        assertThat(fake.callCount).isEqualTo(2)
    }

    @Test
    fun `a genuinely empty answer is not reported as a failure`() = runTest(dispatcher) {
        fake.failing = false
        val viewModel = ItemImageViewModel(fake)

        viewModel.load(item())
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.failed).isFalse()
        assertThat(state.choices).isEmpty()
    }

    /** Answers from its own data, so a retry returning pictures is the fake changing state. */
    private class FakeImageChoicesRepository : ImageChoicesRepository {

        var failing = false
        val options = mutableListOf<ImageChoice>()
        var callCount = 0

        override suspend fun choices(item: ListItem): List<ImageChoice> {
            callCount++
            if (failing) throw IOException("offline")
            return options.toList()
        }

        override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> = error("unused")

        override suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice> = error("unused")
    }
}
