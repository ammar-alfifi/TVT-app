package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of the account tab. It only listens to the profile surface — header, counters,
 * badge ledger and the taste dashboard — so the screen never duplicates the library's streams.
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val accounts: CloudAccountRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observeProfile().collect { value -> _uiState.update { it.copy(profile = value) } }
        }
        viewModelScope.launch {
            profiles.observeStats().collect { value -> _uiState.update { it.copy(stats = value) } }
        }
        viewModelScope.launch {
            profiles.observeBadges().collect { value -> _uiState.update { it.copy(badges = value) } }
        }
        viewModelScope.launch {
            accounts.session.collect { session ->
                _uiState.update { it.copy(cloudUsername = session?.username) }
            }
        }
        viewModelScope.launch {
            profiles.observeDashboard().collect { value ->
                _uiState.update { it.copy(dashboard = value, dashboardLoaded = true) }
            }
        }
    }

    fun onSaveProfile(name: String, imageUrl: String, coverUrl: String) {
        viewModelScope.launch { profiles.updateProfile(name, imageUrl, coverUrl) }
    }

    /** Builds the self-contained share link for the current snapshot. */
    suspend fun shareLink(): String = profiles.shareLink()
}
