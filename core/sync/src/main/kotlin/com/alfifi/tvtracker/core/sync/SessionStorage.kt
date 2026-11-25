package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudSession
import kotlinx.coroutines.flow.Flow

/**
 * The session's persistence surface.
 *
 * Split from [SessionStore] so the repositories can be exercised without an Android `DataStore`;
 * the production binding is still the four web-named keys on disk.
 */
interface SessionStorage {

    val session: Flow<CloudSession?>

    val lastBackupAt: Flow<Long?>

    suspend fun current(): CloudSession?

    suspend fun save(session: CloudSession)

    /** Updates only the avatar; null is an explicit cloud tombstone, not “keep the old one”. */
    suspend fun updateProfileImage(imageUrl: String?)

    suspend fun updateSyncCode(syncCode: Long)

    suspend fun markBackedUp(at: Long)

    /** The complete document the last restore applied; `null` after logout or before the first restore. */
    suspend fun savePendingPayload(documentJson: String?)

    suspend fun pendingPayload(): String?

    suspend fun clear()
}
