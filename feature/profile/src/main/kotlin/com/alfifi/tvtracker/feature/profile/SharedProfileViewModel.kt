package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** State of the read-only shared-profile screen (decoded from a `tvt://profile?data=` link). */
data class SharedProfileUiState(
    val share: ProfileShare? = null,
    val invalid: Boolean = false,
)

/** Decodes a share link into a [ProfileShare] snapshot. */
@HiltViewModel
class SharedProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SharedProfileUiState())
    val uiState: StateFlow<SharedProfileUiState> = _uiState.asStateFlow()

    fun load(payload: String) {
        val share = profiles.decodeShareLink(payload)
        _uiState.value = SharedProfileUiState(share = share, invalid = share == null)
    }
}
