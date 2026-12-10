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
    private var detailJob: Job? = null
    private var favoriteWriteJob: Job? = null

    @Suppress("TooGenericExceptionCaught") // a failed load is the error state
    fun load(personId: Long, force: Boolean = false) {
        if (!force && loadedPersonId == personId) return
        loadedPersonId = personId
        mutableState.value = PersonUiState(loading = true)
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val detail = try {
                repository.personDetail(personId)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }
            // A superseded load never writes: its answer belongs to another person now.
            if (loadedPersonId == personId) {
                mutableState.value = if (detail != null) {
                    mutableState.value.copy(loading = false, detail = detail)
                } else {
                    mutableState.value.copy(loading = false, error = true)
                }
            }
        }
        favoriteJob?.cancel()
        favoriteJob = viewModelScope.launch {
            try {
                detailsRepository.observeIsFavoritePerson(personId).collect { favorite ->
                    mutableState.update { it.copy(isFavorite = favorite) }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                // One bad read must not kill favorite watching (or crash the screen): the
                // toggle simply stays at its last known value until the next open.
            }
        }
    }

    @Suppress("TooGenericExceptionCaught") // a failed write changes nothing; the flow stays truth
    fun onToggleFavorite() {
        if (favoriteWriteJob?.isActive == true) return
        val person = mutableState.value.detail?.person ?: return
        val target = !mutableState.value.isFavorite
        favoriteWriteJob = viewModelScope.launch {
            try {
                detailsRepository.setFavoritePerson(person, target)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                // The favorite flow stays the source of truth; a failed write changes nothing.
            }
        }
    }
}
