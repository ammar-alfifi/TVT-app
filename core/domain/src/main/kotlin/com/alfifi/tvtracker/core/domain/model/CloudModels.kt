package com.alfifi.tvtracker.core.domain.model

/**
 * The local session of a connected Google Drive account.
 *
 * OAuth proves the Google account and grants access to the app-created Drive files; the backup
 * encryption key is independent and derived locally from the user's passphrase. Tokens, key and
 * salt are credentials and are encrypted at rest by SessionStore; the account label is display
 * only and never travels in the backup, file names, metadata or public links.
 */
data class CloudSession(
    /** Display hint (the Google account email/label), local-only. */
    val accountLabel: String = "",
    /** Stable non-sensitive hash of the Google `sub`; binds backups to one Google account. */
    val accountBinding: String = "",
    /** Local public display name; travels inside the encrypted payload and public snapshots. */
    val displayName: String = "",
    /** Base64 AES-256 key derived from the passphrase; empty until the passphrase is set. */
    val encryptionKey: String,
    /** Base64 PBKDF2 salt stored in the encrypted backup header. */
    val keySalt: String = "",
    /** PBKDF2 iteration count used by this account. */
    val iterations: Int = 0,
    /** Random identifier bound into the envelope AAD. */
    val backupId: String = "",
    /** Google Drive refresh token; access tokens stay in memory only. */
    val refreshToken: String = "",
    val backupsFolderId: String = "",
    val sharesFolderId: String = "",
    /** Newest encrypted backup file in the private app folder, when one exists. */
    val latestFileId: String? = null,
    val profileImage: String? = null,
    /**
     * True once an avatar choice was recorded — a real picture or an explicit clear ("" counts as
     * set). A session that never had one must not upload a blank tombstone over a restored
     * picture; SessionStore derives it from the stored key's presence, not the value.
     */
    val profileImageSet: Boolean = profileImage != null,
    /** True when Google refused the token and the user must reconnect the account. */
    val needsReconnect: Boolean = false,
) {
    val isProfileImageMissing: Boolean get() = profileImage.isNullOrBlank()

    /** True once the local encryption key and backup identity exist (passphrase was set). */
    val isConfigured: Boolean
        get() = encryptionKey.isNotBlank() && keySalt.isNotBlank() && backupId.isNotBlank()

    /** True once the Google OAuth connection is established, regardless of passphrase setup. */
    val isConnected: Boolean get() = refreshToken.isNotBlank()

    val provider: String get() = "google-drive"

    /** Never let a log line stringify tokens, keys, salt, or the account label. */
    override fun toString(): String =
        "CloudSession(provider=$provider, encryptionKey=***, keySalt=***, refreshToken=***, " +
            "backupId=$backupId, connected=$isConnected, configured=$isConfigured, " +
            "profileImageSet=$profileImageSet, needsReconnect=$needsReconnect)"
}

/** Why a cloud operation failed, in terms the UI can translate without reading a stack trace. */
enum class CloudFailure {
    NOT_AUTHENTICATED,
    NOT_CONFIGURED,
    INVALID_PASSWORD,
    INVALID_SHARE,
    ACCOUNT_MISMATCH,
    OAUTH_CANCELLED,
    OAUTH_UNAVAILABLE,
    INSUFFICIENT_SCOPE,
    NEEDS_RECONNECT,
    QUOTA_EXCEEDED,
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

/** What a successful upload produced: one verified encrypted backup file in Google Drive. */
data class BackupReceipt(
    val fileId: String,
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
