package com.alfifi.tvtracker.feature.browse.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Search UI state; [searched] distinguishes "no results" from "nothing typed yet". */
data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    val searched: Boolean = false,
    val results: List<SearchResult> = emptyList(),
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: BrowseRepository,
    private val preferences: BrowsePreferences,
) : ViewModel() {

    private val mutableState = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private val mutableHistory = MutableStateFlow(emptyList<String>())
    val history: StateFlow<List<String>> = mutableHistory.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    init {
        viewModelScope.launch { mutableHistory.value = preferences.searchHistory.first() }
        viewModelScope.launch {
            queryFlow
                .debounce(DEBOUNCE_MILLIS)
                .distinctUntilChanged()
                .collect { query -> execute(query) }
        }
    }

    fun onQueryChange(query: String) {
        mutableState.value = mutableState.value.copy(query = query)
        queryFlow.value = query.trim()
    }

    /** IME action: keeps the current results and records the term in history. */
    fun onSubmit() {
        val term = mutableState.value.query.trim()
        if (term.length < MIN_QUERY_LENGTH || mutableState.value.results.isEmpty()) return
        viewModelScope.launch { mutableHistory.value = preferences.addSearchTerm(term) }
    }

    fun onHistorySelected(term: String) {
        mutableState.value = mutableState.value.copy(query = term)
        queryFlow.value = term
    }

    private suspend fun execute(raw: String) {
        val query = raw.trim()
        if (query.length < MIN_QUERY_LENGTH) {
            mutableState.value = SearchUiState(query = raw)
            return
        }
        mutableState.value = mutableState.value.copy(query = raw, loading = true, searched = true)
        val results = runCatching { repository.search(query) }.getOrDefault(emptyList())
        mutableState.value = SearchUiState(
            query = raw,
            loading = false,
            searched = true,
            results = results,
        )
    }

    private companion object {
        const val MIN_QUERY_LENGTH = 2
        const val DEBOUNCE_MILLIS = 350L
    }
}
