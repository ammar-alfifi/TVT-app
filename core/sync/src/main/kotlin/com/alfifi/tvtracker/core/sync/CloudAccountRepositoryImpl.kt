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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registration, sign-in and recovery, byte-compatible with `js/database.js:482-586`.
 *
 * The order matters and is copied from the web: the account document is uploaded first, then the
 * index is rotated, then a real backup replaces the placeholder. Signing in verifies the password
 * against the `_profile.passwordHash` inside the document — not against anything local — so an
 * account created on the web signs in here without a migration step.
 *
 * Guard clauses are used throughout: every failure here is a named protocol answer rather than an
 * exception, and nesting them would bury the happy path.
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

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Serialises account mutations. Two taps on «إنشاء حساب» used to run two registrations at
     * once: both passed the username check and both uploaded an init document, leaving one orphan
     * message in the channel.
     */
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

        val hash = deriveHash(password)
        val now = Instant.now().toString()
        val init = initDocument(normalized, hash, now)
        val upload = gateway.upload(
            fileName = "backup.json",
            bytes = init.toByteArray(Charsets.UTF_8),
            caption = "حساب: $normalized",
        )
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()

        val read = index.read()
        val snapshot = (read as? CloudResult.Success)?.value
        if (snapshot == null) {
            gateway.deleteLogged(message.messageId)
            return read.asFailure()
        }
        val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, normalized, message.messageId)
        when (val written = index.write(rotated, snapshot.messageId)) {
            is CloudResult.Failure -> {
                gateway.deleteLogged(message.messageId)
                return written
            }

            is CloudResult.Success -> dropped?.let { old -> gateway.deleteLogged(old) }
        }

        val created = CloudSession(
            username = normalized,
            passwordHash = hash,
            syncCode = message.messageId,
        )
        sessions.save(created)
        // The web performs the first real backup right after registering; its failure must not fail
        // the registration itself, because the account and the index already exist. Guarded the
        // same way: even a throw out of the export must not escape past a created account
        // (the retry would then be answered USERNAME_TAKEN).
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

        val check = checkDocument(document.payload, password, normalized, snapshot.entries, code)
        val accepted = when (check) {
            is DocumentCheck.Rejected ->
                return CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, check.message)

            is DocumentCheck.Accepted -> check
        }
        val upgraded = WebPasswordHasher.needsUpgrade(accepted.storedHash)
        val session = CloudSession(
            username = normalized,
            passwordHash = if (upgraded) deriveHash(password) else accepted.storedHash,
            syncCode = code,
            profileImage = (accepted.profile["profileImage"] as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() },
        )
        sessions.save(session)
        // A restore failure leaves the user signed in, exactly like the web: the session is valid,
        // and the settings screen offers an explicit retry.
        val restored = backups.restore()
        // A legacy (unsalted) hash is replaced in the document on the first sign-in, after the
        // restore so the upload carries the account's data rather than this device's stale copy.
        // It is therefore gated on the restore having actually applied that document: uploading
        // after a failed restore replaces the account with whatever this device happens to hold,
        // which is the one way a sign-in can destroy the user's library. An upgrade that is
        // skipped here is not lost — the session already carries the new hash, so the next
        // scheduled backup writes it.
        if (upgraded && restored is CloudResult.Success) uploadUpgradedHash()
        return CloudResult.Success(session)
    }

    /**
     * Best-effort upload of the re-hashed document: a failure only delays the upgrade to the next
     * scheduled backup, but a cancellation is not a failure and must keep propagating.
     */
    @Suppress("TooGenericExceptionCaught") // the gateway's failures are not one type.
    private suspend fun uploadUpgradedHash() {
        try {
            backups.backupNow()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "تعذّر رفع التجزئة المرقّاة")
        }
    }

    /**
     * The two empty-input answers, or null when the credentials are worth a network round trip.
     *
     * Split out of [loginLocked] so that method stays one readable sequence of steps rather than
     * a stack of guards (which is also what pushed it past detekt's complexity ceiling).
     */
    private fun credentialProblem(username: String, password: String): CloudResult<CloudSession>? = when {
        password.isEmpty() ->
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "يرجى إدخال كلمة المرور")

        username.isBlank() ->
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "اسم المستخدم مطلوب")

        else -> null
    }

    /**
     * The document the password is checked against: the code the client holds, or the index entry
     * for this name when that code is stale — the same automatic recovery the web performs.
     */
    private suspend fun resolveDocument(
        username: String,
        syncCode: Long?,
        indexed: Map<String, List<Long>>,
    ): CloudResult<DocumentIdentity> {
        val known = WebIndexCodec.current(indexed, username)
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

    /** The fetched payload together with the code it was fetched with. */
    private fun CloudResult<String>.mapIdentity(code: Long): CloudResult<DocumentIdentity> =
        when (this) {
            is CloudResult.Failure -> this
            is CloudResult.Success -> CloudResult.Success(DocumentIdentity(code, value))
        }

    /**
     * Whether the fetched document proves the typed credentials.
     *
     * Split out of [loginLocked] so the sign-in path stays one readable sequence of guards; the
     * two rejections are distinct messages because they are distinct user problems.
     */
    private suspend fun checkDocument(
        payload: String,
        password: String,
        username: String,
        index: Map<String, List<Long>>,
        code: Long,
    ): DocumentCheck {
        val profile = profileOf(payload) ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
        val storedHash = (profile["passwordHash"] as? JsonPrimitive)?.content
            ?: return DocumentCheck.Rejected(WRONG_PASSWORD)
        if (!verifyPassword(password, storedHash)) {
            return DocumentCheck.Rejected(WRONG_PASSWORD)
        }
        if (!ownsDocument(profile, username, index, code)) {
            return DocumentCheck.Rejected(NOT_OWNER)
        }
        return DocumentCheck.Accepted(profile, storedHash)
    }

    override suspend fun logout() {
        // Serialized with login/register: a sign-out tapped mid-login must land after the
        // login's save, not before it (which resurrected the session being cleared).
        accountMutex.withLock { sessions.clear() }
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        sessions.updateProfileImage(imageUrl)
    }

    override suspend fun recoverSyncCode(username: String): CloudResult<Long> {
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()
        val code = WebIndexCodec.current(snapshot.entries, username.trim())
            ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)
        return CloudResult.Success(code)
    }

    override suspend fun isUsernameTaken(username: String): CloudResult<Boolean> {
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()
        return CloudResult.Success(WebIndexCodec.current(snapshot.entries, username) != null)
    }

    private fun initDocument(username: String, hash: String, timestamp: String): String =
        JsonObject(
            mapOf(
                "_init" to JsonPrimitive(true),
                "_profile" to JsonObject(
                    mapOf(
                        "username" to JsonPrimitive(username),
                        "passwordHash" to JsonPrimitive(hash),
                        "createdAt" to JsonPrimitive(timestamp),
                    ),
                ),
                "timestamp" to JsonPrimitive(timestamp),
            ),
        ).toString()

    /**
     * The password alone is not proof of ownership of the name typed above: the sync code is a
     * message id the client chose, and every document in the channel is fetchable. The document
     * must name this account, or the index entry for it must point at this code.
     */
    private fun ownsDocument(
        profile: JsonObject,
        username: String,
        index: Map<String, List<Long>>,
        code: Long,
    ): Boolean {
        val documentUsername = (profile["username"] as? JsonPrimitive)?.content?.trim()
        return if (documentUsername != null) {
            documentUsername == username
        } else {
            index[username]?.contains(code) == true
        }
    }

    /**
     * PBKDF2 is CPU-bound and deliberately slow, so it never runs on the caller's dispatcher: the
     * sign-in screen calls this from `viewModelScope`, which is the main thread.
     */
    private suspend fun deriveHash(password: String): String =
        withContext(Dispatchers.Default) { WebPasswordHasher.derive(password) }

    private suspend fun verifyPassword(password: String, stored: String): Boolean =
        withContext(Dispatchers.Default) { WebPasswordHasher.verify(password, stored) }

    private fun profileOf(payload: String): JsonObject? = runCatching {
        (json.parseToJsonElement(payload) as? JsonObject)?.get("_profile") as? JsonObject
    }.getOrNull()

    /** A document and the sync code it was fetched with — they travel together, never apart. */
    private data class DocumentIdentity(val code: Long, val payload: String)

    /** The two ways a fetched document can fail to prove the typed credentials. */
    private sealed interface DocumentCheck {
        data class Accepted(val profile: JsonObject, val storedHash: String) : DocumentCheck
        data class Rejected(val message: String) : DocumentCheck
    }

    private companion object {
        const val WRONG_PASSWORD = "كلمة المرور غير صحيحة"
        const val NOT_OWNER = "المستند لا يخصّ هذا الاسم"
    }
}
