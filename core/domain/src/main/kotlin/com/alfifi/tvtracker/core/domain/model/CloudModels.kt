package com.alfifi.tvtracker.core.domain.model

/** The four values the web keeps in `localStorage` for a signed-in account. */
data class CloudSession(
    val username: String,
    val passwordHash: String,
    val syncCode: Long,
    val profileImage: String? = null,
    /**
     * True once an avatar choice was recorded — a real picture or an explicit clear ("" counts as
     * set). A session that never had one must not upload a blank tombstone over the web account's
     * own picture; [SessionStore] derives it from the stored key's presence, not the value.
     */
    val profileImageSet: Boolean = profileImage != null,
) {
    val isProfileImageMissing: Boolean get() = profileImage.isNullOrBlank()

    /** Never let a log line stringify the credential verifier or the bearer sync code. */
    override fun toString(): String =
        "CloudSession(username=$username, passwordHash=***, syncCode=***, profileImageSet=$profileImageSet)"
}

/** Why a cloud operation failed, in terms the UI can translate without reading a stack trace. */
enum class CloudFailure {
    NOT_AUTHENTICATED,
    INVALID_PASSWORD,
    USERNAME_TAKEN,
    INVALID_CREDENTIALS,
    NOT_FOUND,
    RATE_LIMITED,
    NETWORK,
    SERVER,
    EMPTY_PAYLOAD,
    CORRUPT_PAYLOAD,
    RESTORE_IN_PROGRESS,
}

/** Either the value, or a typed failure — never an exception crossing into the UI. */
sealed interface CloudResult<out T> {

    data class Success<T>(val value: T) : CloudResult<T>

    data class Failure(
        val reason: CloudFailure,
        val message: String? = null,
        val retryAfterSeconds: Int? = null,
    ) : CloudResult<Nothing>
}

/** What a successful upload produced, mirroring the web's `sendDocument` → `updateIndex` pair. */
data class BackupReceipt(
    val messageId: Long,
    val byteSize: Int,
    val syncedAt: Long,
)

/** What a successful restore applied. */
data class RestoreReceipt(
    val lists: Int,
    val items: Int,
    val titles: Int,
    val restoredAt: Long,
)
