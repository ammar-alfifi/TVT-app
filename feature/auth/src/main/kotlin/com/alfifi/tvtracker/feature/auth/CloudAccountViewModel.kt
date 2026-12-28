package com.alfifi.tvtracker.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.oauth.OAuthCallbackStore
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The account screen's state holder: Google OAuth connection, passphrase setup or restore,
 * backup/restore, reconnect, sign-out and Drive-backup deletion. Every answer is a typed
 * [CloudFailure] the screen can phrase without reading repository messages.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one screen: connection, passphrase, backup, restore, delete, logout
class CloudAccountViewModel @Inject constructor(
    private val accounts: CloudAccountRepository,
    private val backups: CloudBackupRepository,
) : ViewModel() {

    private val form = MutableStateFlow(CloudForm())

    val uiState: StateFlow<CloudAccountUiState> = combine(
        accounts.session,
        backups.lastBackupAt,
        form,
    ) { session, lastBackupAt, current ->
        current.toUiState(session, lastBackupAt)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = CloudAccountUiState(loading = true),
    )

    init {
        viewModelScope.launch {
            OAuthCallbackStore.callback.collect { uri ->
                if (!uri.isNullOrBlank()) {
                    OAuthCallbackStore.consume()
                    completeAuthorization(uri)
                }
            }
        }
    }

    fun onPassphraseChange(value: String) {
        form.update { it.copy(passphrase = value, validation = null, error = null) }
    }

    fun onConfirmPassphraseChange(value: String) {
        form.update { it.copy(confirmPassphrase = value, validation = null, error = null) }
    }

    fun onDisplayNameChange(value: String) {
        form.update { it.copy(displayName = value, validation = null, error = null) }
    }

    /** Starts OAuth and hands the authorization URL to the screen for a Custom Tab. */
    fun startConnect() = start {
        when (val result = accounts.startGoogleAuthorization()) {
            is CloudResult.Success -> form.update { it.copy(launchUrl = result.value, busy = false) }
            is CloudResult.Failure -> fail(result)
        }
    }

    /** The browser was launched (or the user returned without it); allow retrying connection. */
    fun onAuthorizationLaunched() {
        form.update { it.copy(launchUrl = null, busy = false) }
    }

    fun onBrowserUnavailable() {
        form.update {
            it.copy(
                launchUrl = null,
                busy = false,
                validation = null,
                error = CloudFailure.OAUTH_UNAVAILABLE,
            )
        }
    }

    private fun completeAuthorization(uri: String) = start {
        when (val result = accounts.completeGoogleAuthorization(uri)) {
            is CloudResult.Success -> finish(CloudNotice.Connected, clearSecrets = false)
            is CloudResult.Failure -> fail(result)
        }
    }

    fun submitPassphrase() {
        val value = form.value
        val state = uiState.value
        if (state.awaitingRestore) {
            if (value.passphrase.isNotEmpty()) restoreWithPassphrase(value.passphrase)
            return
        }
        val validation = validateSetup(value)
        if (validation != null) {
            form.update { it.copy(validation = validation) }
            return
        }
        start {
            when (val result = accounts.setupPassphrase(value.passphrase, value.displayName.trim())) {
                is CloudResult.Success -> finish(CloudNotice.Configured, clearSecrets = true)
                is CloudResult.Failure -> fail(result)
            }
        }
    }

    private fun restoreWithPassphrase(passphrase: String) = start {
        when (val result = accounts.restoreWithPassphrase(passphrase)) {
            is CloudResult.Success -> finish(CloudNotice.RestoredSession, clearSecrets = true)
            is CloudResult.Failure -> fail(result)
        }
    }

    fun backupNow() = start {
        when (val result = backups.backupNow()) {
            is CloudResult.Success -> finish(CloudNotice.BackedUp, clearSecrets = false)
            is CloudResult.Failure -> fail(result)
        }
    }

    fun restore() = start {
        when (val result = backups.restore()) {
            is CloudResult.Success -> finish(
                CloudNotice.Restored(result.value.lists, result.value.items),
                clearSecrets = false,
            )
            is CloudResult.Failure -> fail(result)
        }
    }

    fun deleteDriveBackups() = start {
        when (val result = accounts.deleteDriveBackups()) {
            is CloudResult.Success -> finish(CloudNotice.Deleted, clearSecrets = true)
            is CloudResult.Failure -> fail(result)
        }
    }

    fun logout() = start {
        accounts.logout()
        finish(CloudNotice.SignedOut, clearSecrets = true)
    }

    @Suppress("TooGenericExceptionCaught")
    private fun start(block: suspend () -> Unit) {
        if (form.value.busy) return
        form.update { it.copy(busy = true, error = null, validation = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(CloudResult.Failure(CloudFailure.SERVER))
            }
        }
    }

    private fun finish(notice: CloudNotice, clearSecrets: Boolean) {
        form.update {
            it.copy(
                busy = false,
                notice = notice,
                passphrase = if (clearSecrets) "" else it.passphrase,
                confirmPassphrase = if (clearSecrets) "" else it.confirmPassphrase,
                launchUrl = null,
            )
        }
    }

    private fun fail(failure: CloudResult.Failure) {
        form.update { it.copy(busy = false, error = failure.reason, launchUrl = null) }
    }

    private fun validateSetup(value: CloudForm): CloudValidation? = when {
        value.displayName.isBlank() -> CloudValidation.DISPLAY_NAME_REQUIRED
        value.passphrase.length < MIN_PASSPHRASE_LENGTH -> CloudValidation.PASSPHRASE_TOO_SHORT
        value.passphrase.none { it.isDigit() } -> CloudValidation.PASSPHRASE_NEEDS_DIGIT
        value.confirmPassphrase != value.passphrase -> CloudValidation.PASSPHRASE_MISMATCH
        else -> null
    }

    private fun CloudForm.toUiState(session: CloudSession?, lastBackupAt: Long?) = CloudAccountUiState(
        loading = false,
        session = session,
        lastBackupAt = lastBackupAt,
        passphrase = passphrase,
        confirmPassphrase = confirmPassphrase,
        displayName = displayName,
        busy = busy,
        error = error,
        validation = validation,
        notice = notice,
        launchUrl = launchUrl,
    )

    private companion object {
        const val MIN_PASSPHRASE_LENGTH = 6
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
