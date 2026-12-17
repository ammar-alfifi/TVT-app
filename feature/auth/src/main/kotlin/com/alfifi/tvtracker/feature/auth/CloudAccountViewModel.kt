package com.alfifi.tvtracker.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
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
 * The account screen's state holder.
 *
 * It validates locally the same way the web form does (`≥ 6` characters and one digit) so an
 * obviously invalid password never reaches the network, and it turns every repository failure into
 * one of the typed [CloudFailure] values the screen already knows how to phrase.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one form: fields, two verbs, three account actions and feedback.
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
        initialValue = CloudAccountUiState(),
    )

    fun onModeChange(mode: CloudFormMode) {
        form.update { it.copy(mode = mode, error = null, validation = null, notice = null) }
    }

    fun onUsernameChange(value: String) {
        form.update { it.copy(username = value, validation = null, error = null) }
    }

    fun onPasswordChange(value: String) {
        form.update { it.copy(password = value, validation = null, error = null) }
    }

    fun onSyncCodeChange(value: String) {
        form.update {
            it.copy(
                syncCode = value.filter { c -> c.isDigit() }.take(MAX_SYNC_CODE_DIGITS),
                validation = null,
            )
        }
    }

    fun submit() {
        val value = form.value
        val validation = validate(value)
        if (validation != null) {
            form.update { it.copy(validation = validation) }
            return
        }
        start { if (value.mode == CloudFormMode.REGISTER) register(value) else signIn(value) }
    }

    fun backupNow() = start {
        when (val result = backups.backupNow()) {
            is CloudResult.Success -> finish(notice = CloudNotice.BackedUp, clearPassword = false)
            is CloudResult.Failure -> fail(result)
        }
    }

    fun restore() = start {
        when (val result = backups.restore()) {
            is CloudResult.Success -> finish(
                notice = CloudNotice.Restored(result.value.lists, result.value.items),
                clearPassword = false,
            )

            is CloudResult.Failure -> fail(result)
        }
    }

    fun logout() = start {
        accounts.logout()
        finish(notice = CloudNotice.SignedOut, clearPassword = true)
    }

    private suspend fun register(value: CloudForm) {
        when (val result = accounts.register(value.username.trim(), value.password)) {
            is CloudResult.Success -> finish(CloudNotice.Registered, clearPassword = true)
            is CloudResult.Failure -> fail(result)
        }
    }

    private suspend fun signIn(value: CloudForm) {
        val code = value.syncCode.toLongOrNull()
        when (val result = accounts.login(value.username.trim(), value.password, code)) {
            is CloudResult.Success -> finish(CloudNotice.SignedIn, clearPassword = true)
            is CloudResult.Failure -> fail(result)
        }
    }

    @Suppress("TooGenericExceptionCaught") // a throwing repository answers SERVER, never strands busy
    private fun start(block: suspend () -> Unit) {
        if (form.value.busy) return
        form.update { it.copy(busy = true, error = null, validation = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                // A throwing repository must never strand busy=true (every button dead).
                fail(CloudResult.Failure(CloudFailure.SERVER))
            }
        }
    }

    private fun finish(notice: CloudNotice, clearPassword: Boolean) {
        form.update {
            it.copy(
                busy = false,
                notice = notice,
                password = if (clearPassword) "" else it.password,
            )
        }
    }

    private fun fail(failure: CloudResult.Failure) {
        form.update { it.copy(busy = false, error = failure.reason) }
    }

    private fun validate(value: CloudForm): CloudValidation? = when {
        value.username.isBlank() -> CloudValidation.USERNAME_REQUIRED
        value.password.length < MIN_PASSWORD_LENGTH -> CloudValidation.PASSWORD_TOO_SHORT
        value.password.none { character -> character.isDigit() } -> CloudValidation.PASSWORD_NEEDS_DIGIT
        // A 19-digit code can exceed Long.MAX_VALUE: toLongOrNull() would silently turn it
        // into «no code» and sign in without the recovery code the user typed.
        value.mode == CloudFormMode.SIGN_IN && value.syncCode.isNotBlank() &&
            value.syncCode.toLongOrNull() == null -> CloudValidation.SYNC_CODE_INVALID
        else -> null
    }

    private fun CloudForm.toUiState(
        session: com.alfifi.tvtracker.core.domain.model.CloudSession?,
        lastBackupAt: Long?,
    ) = CloudAccountUiState(
        mode = mode,
        username = username,
        password = password,
        syncCode = syncCode,
        busy = busy,
        session = session,
        lastBackupAt = lastBackupAt,
        error = error,
        validation = validation,
        notice = notice,
    )

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
        const val MAX_SYNC_CODE_DIGITS = 19
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
