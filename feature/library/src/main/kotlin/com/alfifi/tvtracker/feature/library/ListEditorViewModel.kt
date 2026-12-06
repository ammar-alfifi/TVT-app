package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Create/rename a custom list. A blank value clears the optional description/cover. */
@HiltViewModel
class ListEditorViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ListEditorUiState())
    val uiState: StateFlow<ListEditorUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun load(listId: Long?) {
        if (loadJob != null && _uiState.value.listId == listId) return
        loadJob?.cancel()
        if (listId == null) {
            _uiState.value = ListEditorUiState(loaded = true)
            return
        }
        _uiState.value = ListEditorUiState(listId = listId)
        loadJob = viewModelScope.launch {
            // The row, not the shared hub flow: the editor must open on what it just saved.
            val list = repository.currentList(listId)
            _uiState.update {
                it.copy(
                    name = list?.name.orEmpty(),
                    description = list?.description.orEmpty(),
                    coverUrl = list?.coverUrl.orEmpty(),
                    fields = list?.fields ?: EDITOR_DEFAULT_FIELDS,
                    loaded = true,
                )
            }
        }
    }

    fun onNameChange(value: String) =
        _uiState.update { it.copy(name = value, nameError = false, dirty = true) }

    fun onDescriptionChange(value: String) =
        _uiState.update { it.copy(description = value, dirty = true) }

    fun onCoverChange(value: String) = _uiState.update {
        it.copy(coverUrl = value, coverError = !isValidCover(value), dirty = true)
    }

    fun onSave() {
        val state = _uiState.value
        if (state.name.isBlank()) {
            _uiState.update { it.copy(nameError = true) }
            return
        }
        if (state.coverError) return
        viewModelScope.launch {
            val listId = state.listId
            if (listId == null) {
                val created = repository.createList(state.name, state.description, state.coverUrl)
                repository.updateListFields(created, state.fields)
            } else {
                repository.updateList(listId, state.name, state.description, state.coverUrl)
                repository.updateListFields(listId, state.fields)
            }
            _uiState.update { it.copy(saved = true, dirty = false) }
        }
    }

    /** A blank cover is valid; anything else must be an http(s) image link. */
    private fun isValidCover(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isEmpty() || trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }
}
