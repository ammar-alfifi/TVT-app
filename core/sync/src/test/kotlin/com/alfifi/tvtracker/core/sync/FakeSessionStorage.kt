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

    var legacyMarkedLoggedOut = false
        private set

    override val session: Flow<CloudSession?> = state

    override val lastBackupAt: Flow<Long?> = backedUpAt

    override suspend fun current(): CloudSession? = state.value

    override suspend fun save(session: CloudSession) {
        if (state.value?.accountBinding != session.accountBinding) {
            backedUpAt.value = null
            pending = null
        }
        state.value = session
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        val current = state.value ?: return
        if (current.refreshToken.isBlank()) return
        state.value = current.copy(
            profileImage = imageUrl?.trim().orEmpty(),
            profileImageSet = true,
        )
    }

    override suspend fun updateDriveState(
        backupsFolderId: String,
        sharesFolderId: String,
        latestFileId: String?,
        refreshToken: String?,
    ) {
        val current = state.value ?: return
        state.value = current.copy(
            backupsFolderId = backupsFolderId,
            sharesFolderId = sharesFolderId,
            latestFileId = latestFileId,
            refreshToken = refreshToken ?: current.refreshToken,
        )
    }

    override suspend fun markLegacySessionLoggedOut() {
        legacyMarkedLoggedOut = true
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
