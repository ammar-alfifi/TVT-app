package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test

/** The web-import dialog: a stale inspect and a double confirm are the two expensive mistakes. */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportWebListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val importer = FakeWebImportRepository()

    private fun viewModel() = ImportWebListViewModel(importer = importer)

    // Regression: inspecting publishes the preview only after the payload it belongs to.
    @Test
    fun `happy inspect publishes the preview and clears busy`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onPayloadLoaded("payload-a", WebImportSource.BACKUP_FILE)
        runCurrent()
        assertThat(viewModel.uiState.value.busy).isTrue()

        importer.completeInspect("payload-a")
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.busy).isFalse()
        assertThat(state.invalid).isFalse()
        assertThat(state.preview?.itemCount).isEqualTo(3)
        assertThat(state.source).isEqualTo(WebImportSource.BACKUP_FILE)
    }

    // Regression: a slow inspect for the previous payload must never describe the current one.
    @Test
    fun `a superseded inspect answer never overwrites the current preview`() = runTest(testDispatcher) {
        importer.ignoreCancellation = true
        val viewModel = viewModel()

        viewModel.onPayloadLoaded("payload-a", WebImportSource.BACKUP_FILE)
        runCurrent()
        viewModel.onPayloadLoaded("payload-b", WebImportSource.SHARE_LINK)
        runCurrent()
        importer.completeInspect("payload-b", items = 5)
        runCurrent()
        assertThat(viewModel.uiState.value.preview?.itemCount).isEqualTo(5)

        importer.completeInspect("payload-a", items = 3)
        runCurrent()

        assertThat(viewModel.uiState.value.preview?.itemCount).isEqualTo(5)
        assertThat(viewModel.uiState.value.source).isEqualTo(WebImportSource.SHARE_LINK)
    }

    // Regression: an unreadable payload is «invalid», not a preview of nothing.
    @Test
    fun `an uninspectable payload publishes the invalid state`() = runTest(testDispatcher) {
        importer.previewByPayload["garbage"] = null
        val viewModel = viewModel()

        viewModel.onPayloadLoaded("garbage", WebImportSource.BACKUP_FILE)
        runCurrent()
        importer.completeInspect("garbage")
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.busy).isFalse()
        assertThat(state.invalid).isTrue()
        assertThat(state.preview).isNull()
    }

    // Regression: confirm runs once; a second tap while importing must not import twice.
    @Test
    fun `confirm while an import is in flight does not start a second import`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.onPayloadLoaded("payload-a", WebImportSource.BACKUP_FILE)
        runCurrent()
        importer.completeInspect("payload-a")
        runCurrent()

        viewModel.onConfirm()
        runCurrent()
        assertThat(viewModel.uiState.value.busy).isTrue()

        viewModel.onConfirm()
        runCurrent()
        assertThat(importer.importCalls).isEqualTo(1)

        importer.completeImport("payload-a")
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.busy).isFalse()
        assertThat(state.failed).isFalse()
        assertThat(state.report?.itemsImported).isEqualTo(3)
        assertThat(importer.importCalls).isEqualTo(1)
    }

    // Regression: a failed write is «failed», not «your backup is unreadable».
    @Test
    fun `a failed import publishes failed instead of invalid`() = runTest(testDispatcher) {
        importer.reportByPayload["payload-a"] = null
        val viewModel = viewModel()
        viewModel.onPayloadLoaded("payload-a", WebImportSource.BACKUP_FILE)
        runCurrent()
        importer.completeInspect("payload-a")
        runCurrent()

        viewModel.onConfirm()
        runCurrent()
        importer.completeImport("payload-a")
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.busy).isFalse()
        assertThat(state.failed).isTrue()
        assertThat(state.invalid).isFalse()
        assertThat(state.report).isNull()
    }

    /** Inspect and import stay pending per payload until the test completes them. */
    private class FakeWebImportRepository : WebImportRepository {

        var ignoreCancellation = false
        val previewByPayload = mutableMapOf<String, WebImportPreview?>()
        val reportByPayload = mutableMapOf<String, WebImportReport?>()
        private val inspectGates = mutableMapOf<String, CompletableDeferred<WebImportPreview?>>()
        private val importGates = mutableMapOf<String, CompletableDeferred<WebImportReport?>>()
        var importCalls = 0

        override suspend fun inspect(payload: String): WebImportPreview? {
            val gate = inspectGates.getOrPut(payload) { CompletableDeferred() }
            return if (ignoreCancellation) {
                withContext(NonCancellable) { gate.await() }
            } else {
                gate.await()
            }
        }

        override suspend fun import(
            payload: String,
            source: WebImportSource,
            mode: WebImportMode,
        ): WebImportReport? {
            importCalls++
            val gate = importGates.getOrPut(payload) { CompletableDeferred() }
            return gate.await()
        }

        fun completeInspect(payload: String, items: Int = 3) {
            val preview = if (payload in previewByPayload) {
                previewByPayload[payload]
            } else {
                WebImportPreview(
                    source = WebImportSource.BACKUP_FILE,
                    listNames = listOf("List"),
                    folderCount = 0,
                    itemCount = items,
                    ratingCount = 0,
                    imageCount = 0,
                    alreadyImportedLists = 0,
                )
            }
            inspectGates.getOrPut(payload) { CompletableDeferred() }.complete(preview)
        }

        fun completeImport(payload: String) {
            val report = if (payload in reportByPayload) {
                reportByPayload[payload]
            } else {
                WebImportReport(
                    source = WebImportSource.BACKUP_FILE,
                    foldersCreated = 0,
                    listsCreated = 1,
                    listsMerged = 0,
                    itemsImported = 3,
                    itemsSkipped = 0,
                    ratingsImported = 0,
                    imagesImported = 0,
                    imagesFailed = 0,
                    pendingEnrichment = 0,
                )
            }
            importGates.getOrPut(payload) { CompletableDeferred() }.complete(report)
        }
    }
}
