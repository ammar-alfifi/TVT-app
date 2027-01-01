package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The screen's one decision about the catalog: when to ask TMDB for a page, and what to say about
 * the answer.
 *
 * Kept out of the screen's view model because it is a policy, not state: one automatic page per
 * *fetch shape* (a full local window asks for nothing), and «تحميل المزيد» asks for the next one
 * while TMDB still has it. The cursor is the shape — definition plus order — so switching the
 * list's order re-allows exactly one page instead of leaving the new order without a store (D-F).
 */
internal class SmartListCatalogFetcher(
    private val smartLists: SmartListRepository,
    private val scope: CoroutineScope,
    private val readState: () -> CatalogState,
    private val writeState: (CatalogState) -> Unit,
    /** Called after every fetch with its raw result; the screen uses `added` to stay provisional. */
    private val onFetched: (SmartListCatalogResult) -> Unit = {},
) {

    private var attemptedFor: Pair<SmartListDefinition, SmartListSort>? = null
    private var fetchJob: Job? = null

    /** A new list starts from zero: its shape was never asked for. */
    fun reset() {
        attemptedFor = null
        // The in-flight fetch belongs to the previous list/shape: cancel it so its late
        // answer cannot write FAILED/END over the new screen's state.
        fetchJob?.cancel()
        fetchJob = null
    }

    /**
     * Called after every read of the rows. The page's own size decides: a window that already
     * fills the screen needs no fetch, and one that does not is worth exactly one page.
     */
    fun onPage(definition: SmartListDefinition, sort: SmartListSort, totalCount: Int) {
        val shape = definition to sort
        when {
            attemptedFor == shape -> Unit
            // Support is checked before the window size: an unfetchable list that happens to
            // have a full local window must still say UNSUPPORTED, never offer a fetch that can
            // only answer Unsupported.
            !smartLists.supportsCatalog(definition) -> {
                attemptedFor = shape
                writeState(CatalogState.UNSUPPORTED)
            }

            // A full window already fills the screen: the fetch would only grow the store.
            totalCount >= SMART_PAGE_SIZE -> {
                // The initial state means "nothing was asked yet"; a full window asked for nothing.
                if (readState() == CatalogState.UNSUPPORTED) writeState(CatalogState.IDLE)
            }

            else -> {
                attemptedFor = shape
                fetch(definition, sort)
            }
        }
    }

    /** «تحميل المزيد»: the next page, only while TMDB is known to have one. */
    fun loadMore(definition: SmartListDefinition, sort: SmartListSort) {
        // FAILED is retryable from the same button: leaving it terminal made «تحميل المزيد»
        // a dead control for the rest of the visit after one transient network error.
        val state = readState()
        if (state != CatalogState.IDLE && state != CatalogState.FAILED) return
        // Set synchronously: a second tap in the same frame must already see LOADING.
        writeState(CatalogState.LOADING)
        fetch(definition, sort)
    }

    private fun fetch(definition: SmartListDefinition, sort: SmartListSort) {
        fetchJob?.cancel()
        fetchJob = scope.launch {
            writeState(CatalogState.LOADING)
            // The repository answers Failed for a network error; this is the last line of defence
            // so a fetch can never take the screen down with the rows it was going to add.
            // Cancellation is never a result (runCatchingCancellable rethrows it): a superseded
            // fetch must not write FAILED over its successor's state.
            val result = runCatchingCancellable { smartLists.fetchCatalogPage(definition, sort) }
                .getOrElse { SmartListCatalogResult.Failed }
            onFetched(result)
            writeState(
                when (result) {
                    is SmartListCatalogResult.Stored ->
                        if (result.endReached) CatalogState.END else CatalogState.IDLE

                    SmartListCatalogResult.Unsupported -> CatalogState.UNSUPPORTED
                    SmartListCatalogResult.Failed -> CatalogState.FAILED
                },
            )
        }
    }
}
