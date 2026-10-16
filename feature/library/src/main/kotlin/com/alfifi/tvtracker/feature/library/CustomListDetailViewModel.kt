package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.extension.moved
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Custom-list state holder. Reordering is applied optimistically to the in-memory list and then
 * persisted, so the UI never waits on the database round-trip.
 */
@HiltViewModel
class CustomListDetailViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomListDetailUiState())
    val uiState: StateFlow<CustomListDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** Idempotent: re-entering the same list keeps the existing collectors. */
    fun load(listId: Long) {
        if (loadJob != null && _uiState.value.listId == listId) return
        loadJob?.cancel()
        _uiState.value = CustomListDetailUiState(listId = listId, loading = true)
        loadJob = viewModelScope.launch {
            launch {
                repository.observeLists().collect { lists ->
                    _uiState.update {
                        it.copy(list = lists.firstOrNull { list -> list.id == listId }, loading = false)
                    }
                }
            }
            launch {
                repository.observeListItems(listId).collect { items ->
                    _uiState.update { it.copy(items = items) }
                }
            }
        }
    }

    fun onMove(from: Int, to: Int) {
        val items = _uiState.value.items
        if (from !in items.indices) return
        val target = to.coerceIn(0, items.lastIndex)
        if (from == target) return
        val reordered = items.moved(from, target)
        _uiState.update { it.copy(items = reordered) }
        viewModelScope.launch {
            repository.reorderList(_uiState.value.listId, reordered.map { item -> item.key })
        }
    }

    fun onRemove(item: ListItem) {
        viewModelScope.launch {
            repository.removeFromList(_uiState.value.listId, item.itemKey)
        }
    }

    /** Per-item personal rating (MODIFICATIONS §2.3). */
    fun onSetItemRating(item: ListItem, rating: Double?) {
        viewModelScope.launch {
            repository.setItemRating(_uiState.value.listId, item.itemKey, rating)
        }
    }

    fun onExport() {
        viewModelScope.launch {
            _uiState.update { it.copy(export = repository.exportList(_uiState.value.listId)) }
        }
    }

    fun onExportDismiss() = _uiState.update { it.copy(export = null) }
}
