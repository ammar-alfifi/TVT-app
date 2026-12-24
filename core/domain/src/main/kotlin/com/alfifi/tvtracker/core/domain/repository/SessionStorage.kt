package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CloudSession
import kotlinx.coroutines.flow.Flow

/**
 * The session's persistence surface.
 *
 * Split from SessionStore so the repositories can be exercised without an Android DataStore;
 * the production binding stores derived keys, OAuth refresh tokens and pending payloads encrypted
 * at rest with an AndroidKeyStore key.
 */
interface SessionStorage {

    val session: Flow<CloudSession?>

    val lastBackupAt: Flow<Long?>

    suspend fun current(): CloudSession?

    suspend fun save(session: CloudSession)

    /** Updates only the avatar; null is an explicit cloud tombstone, not “keep the old one”. */
    suspend fun updateProfileImage(imageUrl: String?)

    /** Updates the Drive handles / latest file only for the connected account. */
    suspend fun updateDriveState(
        backupsFolderId: String,
        sharesFolderId: String,
        latestFileId: String?,
        refreshToken: String? = null,
    )

    /** Clears legacy session keys from the previous transport without touching local data. */
    suspend fun markLegacySessionLoggedOut()

    suspend fun markBackedUp(at: Long)

    /** The complete document the last restore applied; `null` after logout or before the first restore. */
    suspend fun savePendingPayload(documentJson: String?)

    suspend fun pendingPayload(): String?

    suspend fun clear()
}
