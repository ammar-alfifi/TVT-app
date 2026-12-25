package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Google Drive account flow: OAuth connection, passphrase setup or restore, reconnect,
 * sign-out and explicit Drive-backup deletion. OAuth tokens are stored encrypted; the local
 * library is never deleted by any of these operations.
 */
@Singleton
@Suppress("ReturnCount", "TooManyFunctions")
class CloudAccountRepositoryImpl @Inject constructor(
    private val sessions: SessionStorage,
    private val oauth: GoogleOAuthClient,
    private val gateway: GoogleDriveGateway,
    private val backups: CloudBackupRepository,
    private val profiles: ProfileHeaderStore,
) : CloudAccountRepository {

    private val accountMutex = Mutex()
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override val session: Flow<CloudSession?> = sessions.session

    override suspend fun startGoogleAuthorization(): CloudResult<String> = oauth.authorizationUrl()

    override suspend fun completeGoogleAuthorization(callbackUri: String): CloudResult<CloudSession> =
        accountMutex.withLock {
            val identity = when (val exchanged = oauth.exchange(callbackUri)) {
                is CloudResult.Failure -> return@withLock exchanged
                is CloudResult.Success -> exchanged.value
            }
            val existing = sessions.current()
            val base = if (
                existing != null &&
                existing.accountBinding == identity.accountBinding &&
                existing.isConfigured
            ) {
                // Reconnect to the same account keeps the local key, backup id and display name.
                existing.copy(
                    accountLabel = identity.accountLabel,
                    refreshToken = identity.refreshToken,
                    needsReconnect = false,
                )
            } else {
                CloudSession(
                    accountLabel = identity.accountLabel,
                    accountBinding = identity.accountBinding,
                    displayName = profiles.profile.first().displayName.takeIf {
                        it.isNotBlank() && it != DEFAULT_PROFILE_NAME
                    }.orEmpty(),
                    encryptionKey = "",
                    refreshToken = identity.refreshToken,
                )
            }
            oauth.rememberAccessToken(identity.accessToken)
            sessions.save(base)
            val folders = when (val discovered = gateway.discover()) {
                is CloudResult.Failure -> return@withLock discovered
                is CloudResult.Success -> discovered.value
            }
            val updated = base.copy(
                backupsFolderId = folders.backupsFolderId,
                sharesFolderId = folders.sharesFolderId,
                latestFileId = folders.latestFileId,
                needsReconnect = false,
            )
            sessions.save(updated)
            folders.latestBackupAt?.let { sessions.markBackedUp(it) }
            CloudResult.Success(updated)
        }

    override suspend fun setupPassphrase(
        passphrase: String,
        displayName: String,
    ): CloudResult<CloudSession> = accountMutex.withLock {
        val session = sessions.current()
            ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        if (!session.isConnected) {
            return@withLock CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
        }
        if (session.needsReconnect) {
            return@withLock CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
        }
        if (!WebPasswordHasher.isValidPassword(passphrase)) {
            return@withLock CloudResult.Failure(CloudFailure.INVALID_PASSWORD)
        }
        val salt = CloudBackupCrypto.newSalt()
        val iterations = CloudBackupCrypto.ITERATIONS
        val key = deriveKey(passphrase, salt, iterations)
        val backupId = CloudBackupCrypto.newBackupId()
        val name = displayName.trim().ifBlank { DEFAULT_PROFILE_NAME }
        profiles.setDisplayName(name)
        val configured = session.copy(
            encryptionKey = CloudBackupCrypto.encode(key),
            keySalt = CloudBackupCrypto.encode(salt),
            iterations = iterations,
            backupId = backupId,
            displayName = name,
            needsReconnect = false,
        )
        sessions.save(configured)
        // The first encrypted backup lands immediately. A failure leaves the local session
        // configured so «حفظ الآن» can retry without asking for the passphrase again.
        val result = backups.backupNow()
        if (result is CloudResult.Failure) return@withLock result
        CloudResult.Success(sessions.current() ?: configured)
    }

    @Suppress("CyclomaticComplexMethod")
    override suspend fun restoreWithPassphrase(passphrase: String): CloudResult<CloudSession> =
        accountMutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (!session.isConnected) {
                return@withLock CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
            }
            if (session.needsReconnect) {
                return@withLock CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
            }
            if (passphrase.isEmpty()) {
                return@withLock CloudResult.Failure(CloudFailure.INVALID_PASSWORD)
            }
            val fileId = session.latestFileId
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_FOUND)
            val sealed = when (val downloaded = gateway.downloadBackup(fileId)) {
                is CloudResult.Failure -> return@withLock downloaded
                is CloudResult.Success -> downloaded.value
            }
            val envelope = CloudBackupCrypto.parse(sealed)
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            val key = deriveKey(passphrase, envelope.salt, envelope.iterations)
            val opened = CloudBackupCrypto.open(envelope, key)
                ?: return@withLock CloudResult.Failure(CloudFailure.INVALID_PASSWORD)
            val profile = profileOf(opened)
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            val binding = (profile["accountBinding"] as? JsonPrimitive)?.content
            if (binding != session.accountBinding) {
                return@withLock CloudResult.Failure(
                    CloudFailure.ACCOUNT_MISMATCH,
                    "This backup belongs to a different Google account",
                )
            }
            val restoredName = (profile["username"] as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() }
                ?: profiles.profile.first().displayName.takeIf { it.isNotBlank() }
                ?: DEFAULT_PROFILE_NAME
            profiles.setDisplayName(restoredName)
            val configured = session.copy(
                encryptionKey = CloudBackupCrypto.encode(key),
                keySalt = CloudBackupCrypto.encode(envelope.salt),
                iterations = envelope.iterations,
                backupId = envelope.backupId,
                displayName = restoredName,
                needsReconnect = false,
            )
            sessions.save(configured)
            // A restore failure leaves the session valid; the explicit restore action can retry.
            backups.restore()
            CloudResult.Success(sessions.current() ?: configured)
        }

    override suspend fun logout() {
        accountMutex.withLock {
            oauth.clearAccessToken()
            sessions.clear()
        }
    }

    override suspend fun deleteDriveBackups(): CloudResult<Unit> = accountMutex.withLock {
        val session = sessions.current()
            ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        if (!session.isConnected) {
            return@withLock CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
        }
        val deleted = gateway.deleteAppData(session.backupsFolderId, session.sharesFolderId)
        if (deleted is CloudResult.Failure) return@withLock deleted
        oauth.revoke(session.refreshToken)
        oauth.clearAccessToken()
        sessions.clear()
        CloudResult.Success(Unit)
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        sessions.updateProfileImage(imageUrl)
    }

    /** PBKDF2 is CPU-bound and deliberately slow, so it never runs on the caller's main thread. */
    private suspend fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray =
        withContext(Dispatchers.Default) {
            CloudBackupCrypto.deriveKey(passphrase, salt, iterations)
        }

    private fun profileOf(payload: String): JsonObject? = runCatching {
        val root = json.parseToJsonElement(payload) as? JsonObject ?: return@runCatching null
        root["_profile"] as? JsonObject
    }.getOrNull()
}
