package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of the account tab. It only listens to the profile surface — header, counters,
 * badge ledger and the taste dashboard — so the screen never duplicates the library's streams.
 *
 * Every stream is restarted from its source on [onRetry]: a failure becomes one state the user
 * can act on, instead of a subscription that died silently and left a skeleton on screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val accounts: CloudAccountRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    /** Bumped by [onRetry]; each stream re-subscribes whenever this changes. */
    private val reload = MutableStateFlow(0)

    init {
        observeStreams()
    }

    private fun observeStreams() {
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeProfile().catch { onStreamError(it) } }
                .collect { value -> _uiState.update { it.copy(profile = value) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeStats().catch { onStreamError(it) } }
                .collect { value -> _uiState.update { it.copy(stats = value) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeBadges().catch { onStreamError(it) } }
                .collect { value -> _uiState.update { it.copy(badges = value) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { accounts.session.catch { onStreamError(it) } }
                .collect { session -> _uiState.update { it.copy(cloudUsername = session?.username) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeDashboard().catch { onStreamError(it) } }
                .collect { value ->
                    _uiState.update { it.copy(dashboard = value, dashboardLoaded = true) }
                }
        }
    }

    /** Cancellation is the scope going away, not a load failure — let it through untouched. */
    private fun onStreamError(error: Throwable) {
        if (error is CancellationException) throw error
        _uiState.update { it.copy(failed = true) }
    }

    /** Re-subscribes every stream and clears the failure; the happy path is unchanged. */
    fun onRetry() {
        _uiState.update { it.copy(failed = false) }
        reload.value += 1
    }

    fun onSaveProfile(imageUrl: String) {
        viewModelScope.launch { profiles.updateProfile(imageUrl) }
    }

    /** Builds the self-contained share link for the current account name. */
    suspend fun shareLink(): String = profiles.shareLink(uiState.value.displayName)
}
