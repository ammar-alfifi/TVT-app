package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** State of the read-only shared-cloud-profile screen (fetched behind a share token). */
data class SharedCloudProfileUiState(
    val profile: SharedCloudProfile? = null,
    val loading: Boolean = true,
    val invalid: Boolean = false,
)

/** Fetches the live profile a `?cloudProfile=…&token=…` link points at. */
@HiltViewModel
class SharedCloudProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SharedCloudProfileUiState())
    val uiState: StateFlow<SharedCloudProfileUiState> = _uiState.asStateFlow()

    fun load(username: String, token: String) {
        viewModelScope.launch {
            val result = try {
                profiles.fetchSharedCloudProfile(username, token)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.value = SharedCloudProfileUiState(loading = false, invalid = true)
                return@launch
            }
            _uiState.value = when (result) {
                is CloudResult.Success -> SharedCloudProfileUiState(
                    profile = result.value,
                    loading = false,
                )
                is CloudResult.Failure -> SharedCloudProfileUiState(loading = false, invalid = true)
            }
        }
    }
}
