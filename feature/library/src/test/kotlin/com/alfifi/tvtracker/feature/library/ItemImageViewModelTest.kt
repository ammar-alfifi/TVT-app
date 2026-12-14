package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test

/**
 * Loading -> choices for the image sheet. The failure/retry half lives in
 * [ItemImageChoicesRetryTest]; this file owns the loading state and the job handover between items.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemImageViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val fake = HangingImageChoicesRepository()

    private fun viewModel() = ItemImageViewModel(repository = fake)

    // Regression: opening the sheet shows loading first, then exactly the fetched choices.
    @Test
    fun `load publishes loading then the choices`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.load(item(key = "movie:1"))
        runCurrent()
        assertThat(viewModel.uiState.value.loading).isTrue()
        assertThat(viewModel.uiState.value.choices).isEmpty()

        fake.complete("movie:1", listOf(ImageChoice(url = "https://example.test/a.jpg")))
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.failed).isFalse()
        assertThat(state.choices.map { it.url }).containsExactly("https://example.test/a.jpg")
    }

    // Regression: loading the same item twice must not refetch its choices.
    @Test
    fun `loading the same item again is a no-op`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(item(key = "movie:1"))
        runCurrent()
        fake.complete("movie:1", emptyList())
        runCurrent()

        viewModel.load(item(key = "movie:1"))
        runCurrent()

        assertThat(fake.callCount).isEqualTo(1)
    }

    // Regression: a new item cancels the prior fetch so its late answer never replaces the new one.
    @Test
    fun `loading a new item cancels the prior fetch`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.load(item(key = "movie:1"))
        runCurrent()
        viewModel.load(item(key = "movie:2"))
        runCurrent()
        fake.complete("movie:2", listOf(ImageChoice(url = "https://example.test/b.jpg")))
        runCurrent()
        fake.complete("movie:1", listOf(ImageChoice(url = "https://example.test/a.jpg")))
        runCurrent()

        assertThat(fake.cancelled).containsExactly("movie:1")
        assertThat(viewModel.uiState.value.choices.map { it.url })
            .containsExactly("https://example.test/b.jpg")
    }

    // Regression: a fetch that ignores cancellation for item A must not overwrite item B's choices.
    @Test
    fun `a cancellation-ignoring fetch for the prior item never overwrites the new item`() =
        runTest(testDispatcher) {
            fake.ignoreCancellation = true
            val viewModel = viewModel()

            viewModel.load(item(key = "movie:1"))
            runCurrent()
            viewModel.load(item(key = "movie:2"))
            runCurrent()
            fake.complete("movie:2", listOf(ImageChoice(url = "https://example.test/b.jpg")))
            runCurrent()
            assertThat(viewModel.uiState.value.choices.map { it.url })
                .containsExactly("https://example.test/b.jpg")

            fake.complete("movie:1", listOf(ImageChoice(url = "https://example.test/a.jpg")))
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.loading).isFalse()
            assertThat(state.failed).isFalse()
            assertThat(state.choices.map { it.url }).containsExactly("https://example.test/b.jpg")
        }

    private fun item(key: String) = ListItem(
        itemKey = key,
        itemType = ListItemType.MOVIE,
        title = "Title",
        subtitle = null,
        workTitle = null,
        imagePath = null,
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = 0,
    )

    /** Every fetch stays pending until the test completes it; a cancelled fetch records its key. */
    private class HangingImageChoicesRepository : ImageChoicesRepository {

        private val gates = mutableMapOf<String, CompletableDeferred<List<ImageChoice>>>()
        val cancelled = mutableListOf<String>()
        var callCount = 0

        var ignoreCancellation = false

        override suspend fun choices(item: ListItem): List<ImageChoice> {
            callCount++
            val gate = gates.getOrPut(item.key) { CompletableDeferred() }
            if (ignoreCancellation) return withContext(NonCancellable) { gate.await() }
            return try {
                gate.await()
            } catch (error: CancellationException) {
                cancelled += item.key
                throw error
            }
        }

        fun complete(key: String, choices: List<ImageChoice>) {
            gates.getOrPut(key) { CompletableDeferred() }.complete(choices)
        }

        override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> = error("unused")

        override suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice> = error("unused")
    }
}
