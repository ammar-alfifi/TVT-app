package com.alfifi.tvtracker.feature.browse.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Search UI state; [searched] distinguishes "no results" from "nothing typed yet". */
data class SearchUiState(
    val query: String = "",
    /** The Anime tab's own search scope (Card 5) — set once by the route that opened search. */
    val animeOnly: Boolean = false,
    /** The local «include donghua» setting, for the anime badge on result cards. */
    val includeDonghua: Boolean = false,
    val loading: Boolean = false,
    val searched: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    // [failed] tells a broken search apart from a completed search that really had no matches.
    val failed: Boolean = false,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: BrowseRepository,
    private val preferences: BrowsePreferences,
    private val appPreferences: AppPreferencesSource,
) : ViewModel() {

    private val mutableState = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private val mutableHistory = MutableStateFlow(emptyList<String>())
    val history: StateFlow<List<String>> = mutableHistory.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    /** Bumped by [retry]: re-runs the current debounced query inside the same collectLatest. */
    private val retryToken = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            try {
                appPreferences.preferences
                    .map { it.includeDonghuaInAnime }
                    .distinctUntilChanged()
                    .collect { donghua ->
                        mutableState.update { it.copy(includeDonghua = donghua) }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A broken preference stream leaves the badge at its last (or default) value;
                // the search itself re-reads the setting below and never dies with the collector.
            }
        }
        // Guarded: a corrupt/unreadable history store must not escape viewModelScope and
        // crash the screen; history simply stays at its default (empty) value.
        viewModelScope.launch {
            runCatchingCancellable { preferences.searchHistory.first() }
                .onSuccess { mutableHistory.value = it }
        }
        viewModelScope.launch {
            queryFlow
                .debounce(DEBOUNCE_MILLIS)
                .distinctUntilChanged()
                .combine(retryToken) { query, _ -> query }
                // A newer query cancels the answer still in flight, so a slow reply for «bre» can
                // never land under «breaking».
                .collectLatest { query -> execute(query) }
        }
    }

    /** Opens the Anime tab's search scope; the default scope stays anime-free (D2). */
    fun setAnimeScope(animeOnly: Boolean) {
        val changed = mutableState.value.animeOnly != animeOnly
        mutableState.update { it.copy(animeOnly = animeOnly) }
        // A scope flip after a search already ran must re-run it: the query flow's
        // distinctUntilChanged would otherwise keep showing the other scope's answers
        // (e.g. anime results after leaving the Anime tab, or none inside it).
        if (changed && mutableState.value.query.trim().length >= MIN_QUERY_LENGTH) {
            retryToken.value += 1
        }
    }

    /**
     * The field owns its text: this and [onHistorySelected] are the only places the query moves.
     *
     * Writing the query back from an answer (or from the debounced flow) is what used to delete
     * characters mid-word: the reply carried the text from 350 ms earlier — trimmed, so a trailing
     * space vanished — and the caret jumped to the end of it.
     */
    fun onQueryChange(query: String) {
        mutableState.update { it.copy(query = query) }
        queryFlow.value = query.trim()
    }

    /** IME action: keeps the current results and records the term in history. */
    fun onSubmit() {
        val term = mutableState.value.query.trim()
        if (term.length < MIN_QUERY_LENGTH) return
        // Guarded like the initial read: a failed write keeps the previous history and must
        // never crash — a later successful submit still records its term.
        viewModelScope.launch {
            runCatchingCancellable { preferences.addSearchTerm(term) }
                .onSuccess { mutableHistory.value = it }
        }
    }

    /** Clears the recent searches; a failed write keeps the previous history visible. */
    fun clearHistory() {
        viewModelScope.launch {
            runCatchingCancellable { preferences.clearSearchHistory() }
                .onSuccess { mutableHistory.value = it }
        }
    }

    fun onHistorySelected(term: String) {
        mutableState.update { it.copy(query = term) }
        queryFlow.value = term
    }

    /**
     * Runs one search and writes back the *answer* only.
     *
     * The query is never written here: the text on screen is whatever the user has typed by now, and
     * a reply that overwrote it would move the caret and drop characters. Cancellation is rethrown
     * so [collectLatest] can discard a reply the user has already typed past.
     */
    private suspend fun execute(raw: String) {
        val query = raw.trim()
        if (query.length < MIN_QUERY_LENGTH) {
            mutableState.update {
                it.copy(loading = false, searched = false, results = emptyList(), failed = false)
            }
            return
        }
        mutableState.update { it.copy(loading = true, searched = true) }
        val results = try {
            if (mutableState.value.animeOnly) {
                // Fresh read, not the collector's last value: the scope must honour the setting
                // even when the badge collector has not emitted yet.
                val donghua = runCatchingCancellable {
                    appPreferences.preferences.first().includeDonghuaInAnime
                }.getOrDefault(mutableState.value.includeDonghua)
                repository.searchAnime(query, donghua)
            } else {
                repository.search(query)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A broken search is a failure, never a successful "no matches" answer.
            mutableState.update {
                it.copy(loading = false, searched = true, results = emptyList(), failed = true)
            }
            return
        }
        mutableState.update {
            it.copy(loading = false, searched = true, results = results, failed = false)
        }
    }

    /** Re-runs the current query immediately, skipping the debounce that led to the failure. */
    fun retry() {
        val query = mutableState.value.query.trim()
        if (query.length < MIN_QUERY_LENGTH) return
        // Through collectLatest, not a side launch: a retry can never land over a newer query.
        retryToken.value += 1
    }

    private companion object {
        const val MIN_QUERY_LENGTH = 2
        const val DEBOUNCE_MILLIS = 350L
    }
}
