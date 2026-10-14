package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
            val list = repository.observeLists().first().firstOrNull { it.id == listId }
            _uiState.update {
                it.copy(
                    name = list?.name.orEmpty(),
                    description = list?.description.orEmpty(),
                    coverUrl = list?.coverUrl.orEmpty(),
                    loaded = true,
                )
            }
        }
    }

    fun onNameChange(value: String) = _uiState.update { it.copy(name = value, nameError = false) }

    fun onDescriptionChange(value: String) = _uiState.update { it.copy(description = value) }

    fun onCoverChange(value: String) = _uiState.update { it.copy(coverUrl = value) }

    fun onSave() {
        val state = _uiState.value
        if (state.name.isBlank()) {
            _uiState.update { it.copy(nameError = true) }
            return
        }
        viewModelScope.launch {
            val listId = state.listId
            if (listId == null) {
                repository.createList(state.name, state.description, state.coverUrl)
            } else {
                repository.updateList(listId, state.name, state.description, state.coverUrl)
            }
            _uiState.update { it.copy(saved = true) }
        }
    }
}
