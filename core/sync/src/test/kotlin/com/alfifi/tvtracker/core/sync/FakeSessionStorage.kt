package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory session, so the repositories can be tested without an Android DataStore. */
class FakeSessionStorage : SessionStorage {

    private val state = MutableStateFlow<CloudSession?>(null)
    private val backedUpAt = MutableStateFlow<Long?>(null)

    var pending: String? = null
        private set

    override val session: Flow<CloudSession?> = state

    override val lastBackupAt: Flow<Long?> = backedUpAt

    override suspend fun current(): CloudSession? = state.value

    override suspend fun save(session: CloudSession) {
        // Mirrors the store: the upload stamp belongs to the account that produced it.
        if (state.value?.username != session.username) backedUpAt.value = null
        state.value = session
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        state.value = state.value?.copy(
            profileImage = imageUrl?.trim().orEmpty(),
            // Mirrors the store: the key is always written for a signed-in session, "" included.
            profileImageSet = true,
        )
    }

    override suspend fun updateSyncCode(syncCode: Long) {
        state.value = state.value?.copy(syncCode = syncCode)
    }

    override suspend fun markBackedUp(at: Long) {
        backedUpAt.value = at
    }

    override suspend fun savePendingPayload(rawJson: String?) {
        pending = rawJson
    }

    override suspend fun pendingPayload(): String? = pending

    override suspend fun clear() {
        state.value = null
        pending = null
    }
}
