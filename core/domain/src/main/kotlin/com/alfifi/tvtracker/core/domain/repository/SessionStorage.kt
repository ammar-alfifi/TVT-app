package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CloudSession
import kotlinx.coroutines.flow.Flow

/**
 * The session's persistence surface.
 *
 * Split from [SessionStore] so the repositories can be exercised without an Android `DataStore`;
 * the production binding stores the derived key and sync code encrypted at rest.
 */
interface SessionStorage {

    val session: Flow<CloudSession?>

    val lastBackupAt: Flow<Long?>

    suspend fun current(): CloudSession?

    suspend fun save(session: CloudSession)

    /** Updates only the avatar; null is an explicit cloud tombstone, not “keep the old one”. */
    suspend fun updateProfileImage(imageUrl: String?)

    suspend fun updateSyncCode(syncCode: Long)

    /** Guarded variant: writes only while [username] is still the signed-in account. */
    suspend fun updateSyncCodeFor(username: String, syncCode: Long) {
        updateSyncCode(syncCode)
    }

    suspend fun markBackedUp(at: Long)

    /** The complete document the last restore applied; `null` after logout or before the first restore. */
    suspend fun savePendingPayload(documentJson: String?)

    suspend fun pendingPayload(): String?

    suspend fun clear()
}
