package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of the account tab. It only listens to the profile surface — header, counters
 * and the taste dashboard — so the screen never duplicates the library's streams.
 *
 * Every stream is restarted from its source on [onRetry]: a failure becomes one state the user
 * can act on, instead of a subscription that died silently and left a skeleton on screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val accounts: CloudAccountRepository,
    private val backups: CloudBackupRepository,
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
                .collect { value -> _uiState.update { it.copy(profile = value, hasLoadedData = true) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeStats().catch { onStreamError(it) } }
                .collect { value -> _uiState.update { it.copy(stats = value, hasLoadedData = true) } }
        }
        viewModelScope.launch {
            reload.flatMapLatest { accounts.session.catch { onStreamError(it) } }
                .collect { session ->
                    _uiState.update {
                        it.copy(
                            cloudLinked = session?.isConfigured == true,
                            cloudAccountLabel = session?.accountLabel,
                            cloudProfileImage = session?.profileImage,
                            hasLoadedData = true,
                        )
                    }
                }
        }
        viewModelScope.launch {
            reload.flatMapLatest { profiles.observeDashboard().catch { onStreamError(it) } }
                .collect { value ->
                    _uiState.update {
                        it.copy(dashboard = value, dashboardLoaded = true, hasLoadedData = true)
                    }
                }
        }
    }

    /**
     * Cancellation is the scope going away, not a load failure — let it through untouched.
     * Loaded values are never cleared here: [ProfileUiState.hasLoadedData] distinguishes a
     * banner over the loaded tab from the full-screen failure when nothing has loaded yet.
     */
    private fun onStreamError(error: Throwable) {
        if (error is CancellationException) throw error
        _uiState.update { it.copy(failed = true) }
    }

    /** Re-subscribes every stream and clears the failure; the happy path is unchanged. */
    fun onRetry() {
        _uiState.update { it.copy(failed = false) }
        reload.value += 1
    }

    fun onSaveProfile(
        imageUrl: String?,
        cloudImage: String? = imageUrl,
        displayName: String? = null,
    ) {
        if (uiState.value.profileSaving) return
        _uiState.update {
            it.copy(profileSaving = true, profileSaveFailed = false, profileCloudSyncFailed = false)
        }
        viewModelScope.launch {
            val localSaved = runCatching {
                if (displayName != null) profiles.updateDisplayName(displayName.trim())
                profiles.updateProfile(imageUrl)
            }
            localSaved.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
            }
            if (localSaved.isFailure) {
                _uiState.update { it.copy(profileSaving = false, profileSaveFailed = true) }
                return@launch
            }
            val cloudSaved = runCatching { accounts.updateProfileImage(cloudImage) }
            cloudSaved.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
            }
            val uploadFailed = cloudSyncFailed(cloudSaved)
            _uiState.update {
                it.copy(
                    profileSaving = false,
                    profileCloudSyncFailed = uploadFailed,
                    profileSaveCompleted = it.profileSaveCompleted + 1,
                )
            }
        }
    }

    /** Consumes the one-shot save acknowledgement after the route closes the editor. */
    fun onProfileSaveHandled() {
        _uiState.update {
            it.copy(profileSaveCompleted = 0, profileSaveFailed = false, profileCloudSyncFailed = false)
        }
    }

    /**
     * True when the cloud avatar or its immediate upload failed — including a session read or a
     * backup that crashed mid-save, which must surface as a sync failure the banner can name
     * instead of a spinner that never clears. Cancellation escapes untouched: the scope is
     * going away, not the save failing.
     */
    private suspend fun cloudSyncFailed(cloudSaved: Result<Unit>): Boolean = runCatching {
        if (cloudSaved.isSuccess && accounts.session.first()?.isConfigured == true) {
            backups.backupNow() is CloudResult.Failure
        } else {
            !cloudSaved.isSuccess
        }
    }.fold(
        onSuccess = { it },
        onFailure = { error ->
            if (error is CancellationException) throw error
            true
        },
    )

    /** Prepares the share link for [scope] under the current account name. */
    suspend fun prepareShare(scope: ProfileShareScope): PreparedProfileShare =
        profiles.prepareShare(uiState.value.displayName, scope)

    /** The live cloud tokens by scope, for the share sheet's link management. */
    suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        profiles.profileShareStatus()

    /** Replaces the cloud token for [scope]; links handed out before stop working. */
    suspend fun rotateShare(scope: ProfileShareScope): CloudResult<String> =
        profiles.rotateProfileShare(scope)

    /** Invalidates the cloud token for [scope]. */
    suspend fun revokeShare(scope: ProfileShareScope): CloudResult<Unit> =
        profiles.revokeProfileShare(scope)
}
