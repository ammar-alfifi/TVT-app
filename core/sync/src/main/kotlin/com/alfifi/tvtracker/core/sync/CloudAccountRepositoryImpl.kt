package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registration, sign-in and recovery for the encrypted backup protocol.
 *
 * An account is an encrypted document stored under a hashed account key in the pinned index.
 * Registration derives an AES key from the password with a fresh random salt, uploads the
 * encrypted init document, rotates the index, and performs the first encrypted backup. Sign-in
 * fetches the document, derives the key from the typed password and salt, and opens the envelope:
 * a successful AEAD decrypt is the password check — no password verifier ever travels to Telegram.
 *
 * Legacy plaintext documents are still readable for migration: a valid legacy password check
 * derives a fresh key and writes an encrypted backup after the restore succeeds. Once migrated,
 * no new plaintext document is ever uploaded.
 */
@Singleton
@Suppress("TooManyFunctions", "ReturnCount")
class CloudAccountRepositoryImpl @Inject constructor(
    private val sessions: SessionStorage,
    private val gateway: TelegramGateway,
    private val index: CloudIndex,
    private val documents: CloudDocuments,
    private val backups: CloudBackupRepository,
) : CloudAccountRepository {

    private val accountMutex = Mutex()

    override val session: Flow<CloudSession?> = sessions.session

    override suspend fun register(username: String, password: String): CloudResult<CloudSession> =
        accountMutex.withLock { registerLocked(username, password) }

    private suspend fun registerLocked(username: String, password: String): CloudResult<CloudSession> {
        if (!WebPasswordHasher.isValidPassword(password)) {
            return CloudResult.Failure(CloudFailure.INVALID_PASSWORD)
        }
        val normalized = username.trim()
        if (normalized.isEmpty()) {
            return CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "اسم المستخدم مطلوب")
        }
        when (val taken = isUsernameTaken(normalized)) {
            is CloudResult.Failure -> return taken
            is CloudResult.Success -> if (taken.value) {
                return CloudResult.Failure(CloudFailure.USERNAME_TAKEN)
            }
        }

        val salt = CloudBackupCrypto.newSalt()
        val iterations = CloudBackupCrypto.ITERATIONS
        val key = deriveKey(password, salt, iterations)
        val now = Instant.now().toString()
        val init = initDocument(normalized, now)
        val sealed = CloudBackupCrypto.seal(init, key, normalized, salt, iterations, emptyList())
        val upload = gateway.upload(
            fileName = "tvt_init.tvt",
            bytes = sealed.toByteArray(Charsets.UTF_8),
            caption = INIT_CAPTION,
        )
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()

        val read = index.read()
        val snapshot = (read as? CloudResult.Success)?.value
        if (snapshot == null) {
            gateway.deleteLogged(message.messageId)
            return read.asFailure()
        }
        val accountKey = CloudAccountKey.of(normalized)
        val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, accountKey, message.messageId)
        when (val written = index.write(rotated, snapshot.messageId)) {
            is CloudResult.Failure -> {
                gateway.deleteLogged(message.messageId)
                return written
            }

            is CloudResult.Success -> dropped?.let { old -> gateway.deleteLogged(old) }
        }

        val created = CloudSession(
            username = normalized,
            encryptionKey = CloudBackupCrypto.encode(key),
            syncCode = message.messageId,
            keySalt = CloudBackupCrypto.encode(salt),
        )
        sessions.save(created)
        // The first real backup replaces the init placeholder; its failure must not fail
        // registration because the account and index already exist.
        runCatching { backups.backupNow() }
            .onFailure { error ->
                if (error is CancellationException) throw error
                Timber.w(error, "first backup after registering failed")
            }
        return CloudResult.Success(sessions.current() ?: created)
    }

    override suspend fun login(
        username: String,
        password: String,
        syncCode: Long?,
    ): CloudResult<CloudSession> = accountMutex.withLock {
        loginLocked(username, password, syncCode)
    }

    private suspend fun loginLocked(
        username: String,
        password: String,
        syncCode: Long?,
    ): CloudResult<CloudSession> {
        credentialProblem(username, password)?.let { return it }
        val normalized = username.trim()
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()
        val document = when (val resolved = resolveDocument(normalized, syncCode, snapshot.entries)) {
            is CloudResult.Failure -> return resolved
            is CloudResult.Success -> resolved.value
        }
        val code = document.code

        val check = verifyDocument(document.payload, password, normalized, snapshot.entries, code)
        val accepted = when (check) {
            is DocumentCheck.Rejected ->
                return CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, check.message)

            is DocumentCheck.Accepted -> check
        }
        val profile = profileOf(accepted.payload)
        val session = CloudSession(
            username = normalized,
            encryptionKey = CloudBackupCrypto.encode(accepted.key),
            syncCode = code,
            keySalt = accepted.salt,
            profileImage = (profile?.get("profileImage") as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() },
        )
        sessions.save(session)
        // A restore failure leaves the user signed in, exactly like the existing protocol: the
        // session is valid and settings offers an explicit retry.
        val restored = backups.restore()
        // A legacy plaintext document is re-uploaded encrypted only after the restore applied it;
        // uploading after a failed restore would replace the account with this device's state.
        if (accepted.migrated && restored is CloudResult.Success) migrateLegacyBackup()
        // The migration backup rotates the sync code; return the persisted session, not the stale
        // pre-migration snapshot.
        return CloudResult.Success(sessions.current() ?: session)
    }

    /** Best-effort encrypted migration after a successful legacy restore; cancellation propagates. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun migrateLegacyBackup() {
        try {
            backups.backupNow()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "تعذّر ترحيل النسخة القديمة إلى الصيغة المشفّرة")
        }
    }

    private fun credentialProblem(username: String, password: String): CloudResult<CloudSession>? = when {
        password.isEmpty() ->
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "يرجى إدخال كلمة المرور")

        username.isBlank() ->
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "اسم المستخدم مطلوب")

        else -> null
    }

    /**
     * The document the password is checked against: the code the client holds, or the index entry
     * for this account key (legacy plaintext names fall back to the old key so migration works).
     */
    private suspend fun resolveDocument(
        username: String,
        syncCode: Long?,
        indexed: Map<String, List<Long>>,
    ): CloudResult<DocumentIdentity> {
        val accountKey = CloudAccountKey.of(username)
        val known = WebIndexCodec.current(indexed, accountKey)
            ?: WebIndexCodec.current(indexed, username)
        val code = syncCode ?: known ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)
        val verification = documents.fetch(code)
        if (verification is CloudResult.Failure &&
            verification.reason == CloudFailure.NOT_FOUND &&
            known != null
        ) {
            return documents.fetch(known).mapIdentity(known)
        }
        return verification.mapIdentity(code)
    }

    private fun CloudResult<String>.mapIdentity(code: Long): CloudResult<DocumentIdentity> =
        when (this) {
            is CloudResult.Failure -> this
            is CloudResult.Success -> CloudResult.Success(DocumentIdentity(code, value))
        }

    /**
     * Proves the typed credentials and returns the decrypted payload + derived key.
     *
     * New documents: derive the key from the envelope's salt/iterations and open the AEAD envelope;
     * a wrong password/tampered ciphertext fails authentication and is rejected. Legacy documents:
     * verify the old salted hash, then derive a fresh encryption key for the migration upload.
     */
    private suspend fun verifyDocument(
        payload: String,
        password: String,
        username: String,
        index: Map<String, List<Long>>,
        code: Long,
    ): DocumentCheck {
        val envelope = CloudBackupCrypto.parse(payload)
        if (envelope != null) {
            val key = deriveKey(password, envelope.salt, envelope.iterations)
            val opened = CloudBackupCrypto.open(envelope, key, username)
                ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
            val profile = profileOf(opened) ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
            if (!ownsDocument(profile, username, index, code)) {
                return DocumentCheck.Rejected(NOT_OWNER)
            }
            return DocumentCheck.Accepted(
                payload = opened,
                key = key,
                salt = CloudBackupCrypto.encode(envelope.salt),
                migrated = false,
            )
        }
        val profile = profileOf(payload) ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
        val storedHash = (profile["passwordHash"] as? JsonPrimitive)?.content
            ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
        if (!verifyPassword(password, storedHash)) {
            return DocumentCheck.Rejected(WRONG_PASSWORD)
        }
        if (!ownsDocument(profile, username, index, code)) {
            return DocumentCheck.Rejected(NOT_OWNER)
        }
        val salt = CloudBackupCrypto.newSalt()
        val key = deriveKey(password, salt, CloudBackupCrypto.ITERATIONS)
        return DocumentCheck.Accepted(
            payload = payload,
            key = key,
            salt = CloudBackupCrypto.encode(salt),
            migrated = true,
        )
    }

    override suspend fun logout() {
        // Serialized with login/register: a sign-out tapped mid-login must land after the login's
        // save, not before it.
        accountMutex.withLock { sessions.clear() }
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        sessions.updateProfileImage(imageUrl)
    }

    override suspend fun recoverSyncCode(username: String): CloudResult<Long> {
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()
        val normalized = username.trim()
        val code = WebIndexCodec.current(snapshot.entries, CloudAccountKey.of(normalized))
            ?: WebIndexCodec.current(snapshot.entries, normalized)
            ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)
        return CloudResult.Success(code)
    }

    override suspend fun isUsernameTaken(username: String): CloudResult<Boolean> {
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()
        val normalized = username.trim()
        val taken = WebIndexCodec.current(snapshot.entries, CloudAccountKey.of(normalized)) != null ||
            WebIndexCodec.current(snapshot.entries, normalized) != null
        return CloudResult.Success(taken)
    }

    private fun initDocument(username: String, timestamp: String): String =
        JsonObject(
            mapOf(
                "_init" to JsonPrimitive(true),
                "_profile" to JsonObject(
                    mapOf(
                        "username" to JsonPrimitive(username),
                        "createdAt" to JsonPrimitive(timestamp),
                    ),
                ),
                "timestamp" to JsonPrimitive(timestamp),
            ),
        ).toString()

    /**
     * The decrypted profile must name this account (the AEAD AAD already binds the envelope to the
     * typed username), or the legacy index entry must point at this code.
     */
    private fun ownsDocument(
        profile: JsonObject,
        username: String,
        index: Map<String, List<Long>>,
        code: Long,
    ): Boolean {
        val documentUsername = (profile["username"] as? JsonPrimitive)?.content?.trim()
        if (documentUsername != null) return documentUsername == username
        val accountKey = CloudAccountKey.of(username)
        return index[accountKey]?.contains(code) == true || index[username]?.contains(code) == true
    }

    /** PBKDF2 is CPU-bound and deliberately slow, so it never runs on the caller's main thread. */
    private suspend fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray =
        withContext(Dispatchers.Default) {
            CloudBackupCrypto.deriveKey(password, salt, iterations)
        }

    private suspend fun verifyPassword(password: String, stored: String): Boolean =
        withContext(Dispatchers.Default) { WebPasswordHasher.verify(password, stored) }

    private fun profileOf(payload: String): JsonObject? = runCatching {
        (telegramJson.parseToJsonElement(payload) as? JsonObject)?.get("_profile") as? JsonObject
    }.getOrNull()

    private data class DocumentIdentity(val code: Long, val payload: String)

    private sealed interface DocumentCheck {
        data class Accepted(
            val payload: String,
            val key: ByteArray,
            val salt: String,
            val migrated: Boolean,
        ) : DocumentCheck

        data class Rejected(val message: String) : DocumentCheck
    }

    private companion object {
        const val WRONG_PASSWORD = "كلمة المرور غير صحيحة"
        const val NOT_OWNER = "المستند لا يخصّ هذا الاسم"
        const val INIT_CAPTION = "WatchTracker account init"
    }
}
