package com.alfifi.tvtracker.feature.auth

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudSession

/** Client-side validation, checked before any request leaves the device. */
enum class CloudValidation {
    PASSPHRASE_TOO_SHORT,
    PASSPHRASE_NEEDS_DIGIT,
    PASSPHRASE_MISMATCH,
    DISPLAY_NAME_REQUIRED,
}

/** What the last successful action was, so the screen can say something concrete. */
sealed interface CloudNotice {
    data object Connected : CloudNotice
    data object Configured : CloudNotice
    data object RestoredSession : CloudNotice
    data class Restored(val lists: Int, val items: Int) : CloudNotice
    data object BackedUp : CloudNotice
    data object SignedOut : CloudNotice
    data object Deleted : CloudNotice
}

data class CloudAccountUiState(
    /** True until the stored session and last-backup time have emitted. */
    val loading: Boolean = false,
    val session: CloudSession? = null,
    val lastBackupAt: Long? = null,
    val passphrase: String = "",
    val confirmPassphrase: String = "",
    val displayName: String = "",
    val busy: Boolean = false,
    val error: CloudFailure? = null,
    val validation: CloudValidation? = null,
    val notice: CloudNotice? = null,
    /** One-shot OAuth URL to open in a Custom Tab; cleared once launched. */
    val launchUrl: String? = null,
) {
    val connected: Boolean get() = session?.isConnected == true
    val signedIn: Boolean get() = session?.isConfigured == true
    val awaitingSetup: Boolean get() = session != null && !session.isConfigured && session.latestFileId == null
    val awaitingRestore: Boolean get() = session != null && !session.isConfigured && session.latestFileId != null
    val needsReconnect: Boolean get() = session != null && session.isConfigured && session.needsReconnect
    val canConnect: Boolean get() = !busy
    val canSubmitSetup: Boolean get() = !busy && passphrase.isNotEmpty() &&
        confirmPassphrase.isNotEmpty() && displayName.isNotBlank()
    val canSubmitRestore: Boolean get() = !busy && passphrase.isNotEmpty()
}

/** The editable half of the state; the session and timestamp come from the repositories. */
internal data class CloudForm(
    val passphrase: String = "",
    val confirmPassphrase: String = "",
    val displayName: String = "",
    val busy: Boolean = false,
    val error: CloudFailure? = null,
    val validation: CloudValidation? = null,
    val notice: CloudNotice? = null,
    val launchUrl: String? = null,
)
