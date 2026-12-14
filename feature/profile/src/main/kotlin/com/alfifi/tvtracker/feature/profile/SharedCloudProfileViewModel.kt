package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudFailure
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
    /**
     * The fetch failed for a reason that can heal on its own (network, server, rate limit):
     * the screen offers a retry instead of calling the link broken. Terminal failures —
     * a refused token, a missing account — stay in [invalid] and never distinguish themselves
     * in the UI, so the screen cannot be used to probe whether an account exists.
     */
    val retryable: Boolean = false,
)

/** Fetches the live profile a `?cloudProfile=…&token=…` link points at. */
@HiltViewModel
class SharedCloudProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SharedCloudProfileUiState())
    val uiState: StateFlow<SharedCloudProfileUiState> = _uiState.asStateFlow()

    // Kept inside the ViewModel only: the token that opened the link is never put in the
    // UiState, so no composable, semantics tree or saved state can leak it.
    private var lastUsername: String? = null
    private var lastToken: String? = null

    fun load(username: String, token: String) {
        lastUsername = username
        lastToken = token
        _uiState.value = SharedCloudProfileUiState()
        viewModelScope.launch {
            val result = try {
                profiles.fetchSharedCloudProfile(username, token)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.value = SharedCloudProfileUiState(loading = false, retryable = true)
                return@launch
            }
            _uiState.value = when (result) {
                is CloudResult.Success -> SharedCloudProfileUiState(
                    profile = result.value,
                    loading = false,
                )
                is CloudResult.Failure -> if (result.reason.isRetryable) {
                    SharedCloudProfileUiState(loading = false, retryable = true)
                } else {
                    SharedCloudProfileUiState(loading = false, invalid = true)
                }
            }
        }
    }

    /** Re-runs the last fetch with the same credentials — the remedy for a healed network. */
    fun retry() {
        val username = lastUsername ?: return
        val token = lastToken ?: return
        load(username, token)
    }
}

private val CloudFailure.isRetryable: Boolean
    get() = this in RETRYABLE_FAILURES

private val RETRYABLE_FAILURES = setOf(
    CloudFailure.NETWORK,
    CloudFailure.SERVER,
    CloudFailure.RATE_LIMITED,
    CloudFailure.RESTORE_IN_PROGRESS,
)
