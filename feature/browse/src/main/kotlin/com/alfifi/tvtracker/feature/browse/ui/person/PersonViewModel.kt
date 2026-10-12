package com.alfifi.tvtracker.feature.browse.ui.person

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PersonUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val detail: PersonDetail? = null,
)

/** Loads a single person's details + known-for credits on demand. */
@HiltViewModel
class PersonViewModel @Inject constructor(
    private val repository: BrowseRepository,
) : ViewModel() {

    private val mutableState = MutableStateFlow(PersonUiState())
    val state: StateFlow<PersonUiState> = mutableState.asStateFlow()

    private var loadedPersonId: Long? = null

    fun load(personId: Long, force: Boolean = false) {
        if (!force && loadedPersonId == personId) return
        loadedPersonId = personId
        mutableState.value = PersonUiState(loading = true)
        viewModelScope.launch {
            mutableState.value = runCatching { repository.personDetail(personId) }.fold(
                onSuccess = { detail -> PersonUiState(loading = false, detail = detail) },
                onFailure = { PersonUiState(loading = false, error = true) },
            )
        }
    }
}
