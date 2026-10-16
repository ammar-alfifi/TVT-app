package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaSummary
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
 * Backs the "add to list" sheet. Membership is observed per title, so the check marks stay correct
 * even when the same title is edited from the library screen in the background.
 */
@HiltViewModel
class AddToListViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddToListUiState())
    val uiState: StateFlow<AddToListUiState> = _uiState.asStateFlow()

    private var membershipJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeLists().collect { lists -> _uiState.update { it.copy(lists = lists) } }
        }
    }

    /** Binds the sheet to a title (called every time it opens). */
    fun load(media: MediaSummary) {
        _uiState.update { it.copy(target = media, newListName = "") }
        membershipJob?.cancel()
        val key = media.toListItemRef().itemKey
        membershipJob = viewModelScope.launch {
            repository.observeListIdsFor(key)
                .collect { ids -> _uiState.update { it.copy(memberListIds = ids) } }
        }
    }

    fun onToggleMembership(listId: Long) {
        val media = _uiState.value.target ?: return
        val isMember = listId in _uiState.value.memberListIds
        viewModelScope.launch {
            if (isMember) {
                repository.removeFromList(listId, media.toListItemRef().itemKey)
            } else {
                repository.addToList(listId, media.toListItemRef(), media.toListItemSnapshot())
            }
        }
    }

    fun onNewListNameChange(value: String) = _uiState.update { it.copy(newListName = value) }

    fun onCreateAndAdd() {
        val media = _uiState.value.target ?: return
        val name = _uiState.value.newListName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            val listId = repository.createList(name, null, null)
            repository.addToList(listId, media.toListItemRef(), media.toListItemSnapshot())
            _uiState.update { it.copy(newListName = "") }
        }
    }
}

/** A movie/series summary maps to its web-compatible key (MODIFICATIONS §2.1). */
internal fun MediaSummary.toListItemRef(): ListItemRef =
    if (mediaType == "tv") ListItemRef.Series(mediaId) else ListItemRef.Movie(mediaId)

/** Display snapshot captured at add time (offline-first rendering). */
internal fun MediaSummary.toListItemSnapshot(): ListItemSnapshot = ListItemSnapshot(
    title = title,
    subtitle = releaseDate?.take(4),
    imagePath = posterPath,
)
