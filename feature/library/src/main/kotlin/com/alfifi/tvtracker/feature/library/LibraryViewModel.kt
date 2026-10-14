package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Library state holder. Every section is an independent Room stream, so a rating/watched toggle
 * made on the details screen updates the counters and grids without any refresh call.
 */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    /** Drives the watchlist/watched streams so a kind switch only re-subscribes those two. */
    private val kindFlow = MutableStateFlow(MediaKind.MOVIE)

    init {
        viewModelScope.launch {
            repository.observeStats().collect { stats ->
                _uiState.update { it.copy(stats = stats, loading = false) }
            }
        }
        viewModelScope.launch {
            repository.observeLists().collect { lists -> _uiState.update { it.copy(lists = lists) } }
        }
        viewModelScope.launch {
            kindFlow.flatMapLatest { repository.observeWatchlist(it.raw) }
                .collect { entries -> _uiState.update { it.copy(watchlist = entries) } }
        }
        viewModelScope.launch {
            kindFlow.flatMapLatest { repository.observeWatched(it.raw) }
                .collect { entries -> _uiState.update { it.copy(watched = entries) } }
        }
        viewModelScope.launch {
            repository.observeRated().collect { entries -> _uiState.update { it.copy(rated = entries) } }
        }
    }

    fun onTabSelect(tab: LibraryTab) = _uiState.update { it.copy(tab = tab) }

    fun onKindSelect(kind: MediaKind) {
        kindFlow.value = kind
        _uiState.update { it.copy(kind = kind) }
    }

    fun onRatingFilterSelect(filter: RatingFilter) = _uiState.update { it.copy(ratingFilter = filter) }

    fun onRatingSortSelect(sort: RatingSort) = _uiState.update { it.copy(ratingSort = sort) }

    fun onDeleteList(id: Long) {
        viewModelScope.launch { repository.deleteList(id) }
    }

    fun onDuplicateList(id: Long) {
        viewModelScope.launch { repository.duplicateList(id) }
    }
}
