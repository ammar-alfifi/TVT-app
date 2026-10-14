package com.alfifi.tvtracker.feature.browse.ui.person

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PersonUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val detail: PersonDetail? = null,
    val isFavorite: Boolean = false,
)

/** Loads a single person's details + known-for credits and tracks the favorites toggle. */
@HiltViewModel
class PersonViewModel @Inject constructor(
    private val repository: BrowseRepository,
    private val detailsRepository: DetailsRepository,
) : ViewModel() {

    private val mutableState = MutableStateFlow(PersonUiState())
    val state: StateFlow<PersonUiState> = mutableState.asStateFlow()

    private var loadedPersonId: Long? = null
    private var favoriteJob: Job? = null

    fun load(personId: Long, force: Boolean = false) {
        if (!force && loadedPersonId == personId) return
        loadedPersonId = personId
        mutableState.value = PersonUiState(loading = true)
        viewModelScope.launch {
            mutableState.value = runCatching { repository.personDetail(personId) }.fold(
                onSuccess = { detail ->
                    mutableState.value.copy(loading = false, detail = detail)
                },
                onFailure = { mutableState.value.copy(loading = false, error = true) },
            )
        }
        favoriteJob?.cancel()
        favoriteJob = viewModelScope.launch {
            detailsRepository.observeIsFavoritePerson(personId).collect { favorite ->
                mutableState.update { it.copy(isFavorite = favorite) }
            }
        }
    }

    fun onToggleFavorite() {
        val person = mutableState.value.detail?.person ?: return
        viewModelScope.launch {
            detailsRepository.setFavoritePerson(person, !mutableState.value.isFavorite)
        }
    }
}
