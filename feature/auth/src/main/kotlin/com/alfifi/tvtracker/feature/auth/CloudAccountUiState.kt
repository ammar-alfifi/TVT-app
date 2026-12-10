package com.alfifi.tvtracker.feature.auth

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudSession

/** Which half of the form the user is looking at. */
enum class CloudFormMode { SIGN_IN, REGISTER }

/** Client-side validation, checked before any request leaves the device. */
enum class CloudValidation { USERNAME_REQUIRED, PASSWORD_TOO_SHORT, PASSWORD_NEEDS_DIGIT, SYNC_CODE_INVALID }

/** What the last successful action was, so the screen can say something concrete. */
sealed interface CloudNotice {
    data object Registered : CloudNotice

    data object SignedIn : CloudNotice

    data object BackedUp : CloudNotice

    data class Restored(val lists: Int, val items: Int) : CloudNotice

    data object SignedOut : CloudNotice
}

data class CloudAccountUiState(
    val mode: CloudFormMode = CloudFormMode.REGISTER,
    val username: String = "",
    val password: String = "",
    val syncCode: String = "",
    val busy: Boolean = false,
    val session: CloudSession? = null,
    val lastBackupAt: Long? = null,
    val error: CloudFailure? = null,
    val validation: CloudValidation? = null,
    val notice: CloudNotice? = null,
) {
    val signedIn: Boolean get() = session != null

    val canSubmit: Boolean get() = !busy && username.isNotBlank() && password.isNotEmpty()
}

/** The editable half of the state; the session and the timestamp come from the repositories. */
internal data class CloudForm(
    val mode: CloudFormMode = CloudFormMode.REGISTER,
    val username: String = "",
    val password: String = "",
    val syncCode: String = "",
    val busy: Boolean = false,
    val error: CloudFailure? = null,
    val validation: CloudValidation? = null,
    val notice: CloudNotice? = null,
)
