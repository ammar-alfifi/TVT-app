package com.ammar.tvtracker.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.browse.BrowseRepository
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val results: List<MediaItem> = emptyList(),
    val totalPages: Int = 0,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isError: Boolean = false,
    val personName: String = "",
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: BrowseRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null
    private var searchPage = 1
    private var currentQuery = ""
    private var searchExhausted = false
    private val seenIds = mutableSetOf<Int>()
    private var currentPersonId: Int? = null

    fun setInitialQuery(query: String) {
        if (query.isNotBlank() && currentPersonId == null) {
            onQuery(query)
        }
    }

    fun setPersonSearch(personId: Int, personName: String) {
        currentPersonId = personId
        searchJob?.cancel()
        _uiState.value = SearchUiState(query = personName, isSearching = true, personName = personName)
        viewModelScope.launch {
            try {
                val items = repository.searchPersonCredits(personId)
                _uiState.value = _uiState.value.copy(
                    results = items, totalPages = 1,
                    isSearching = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TVTrackerLogger.e("Person search failed", e)
                _uiState.value = _uiState.value.copy(isSearching = false, isError = true)
            }
        }
    }

    fun onQuery(query: String) {
        currentPersonId = null
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.value = SearchUiState()
            currentQuery = ""
            searchPage = 1
            searchExhausted = false
            seenIds.clear()
            return
        }
        if (query == currentQuery) return
        currentQuery = query
        searchPage = 1
        searchExhausted = false
        seenIds.clear()
        _uiState.value = _uiState.value.copy(query = query, isSearching = true, isError = false, personName = "")
        searchJob = viewModelScope.launch {
            delay(500)
            try {
                val result = repository.searchContent(query, searchPage)
                seenIds.addAll(result.items.map { it.id })
                _uiState.value = _uiState.value.copy(
                    results = result.items, totalPages = result.totalPages,
                    isSearching = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TVTrackerLogger.e("Search failed", e)
                _uiState.value = _uiState.value.copy(isSearching = false, isError = true)
            }
        }
    }

    fun loadMore() {
        val s = _uiState.value
        if (s.isLoadingMore || searchExhausted || currentQuery.isBlank() || currentPersonId != null) return
        _uiState.value = s.copy(isLoadingMore = true)
        viewModelScope.launch {
            try {
                searchPage++
                val result = repository.searchContent(currentQuery, searchPage)
                val deduped = result.items.filter { seenIds.add(it.id) }
                val exhausted = deduped.isEmpty() || searchPage >= result.totalPages
                _uiState.value = _uiState.value.copy(
                    results = _uiState.value.results + deduped,
                    totalPages = result.totalPages,
                    isLoadingMore = false,
                )
                if (exhausted) {
                    searchPage--
                    searchExhausted = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchPage--
                _uiState.value = _uiState.value.copy(isLoadingMore = false)
                TVTrackerLogger.e("loadMoreSearch failed", e)
            }
        }
    }

    fun clear() {
        currentPersonId = null
        searchJob?.cancel()
        _uiState.value = SearchUiState()
        currentQuery = ""
        searchPage = 1
        searchExhausted = false
        seenIds.clear()
    }
}
