package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

    override val session: Flow<CloudSession?> = sessions.session

    override suspend fun register(username: String, password: String): CloudResult<CloudSession> {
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

        val hash = WebPasswordHasher.hash(password)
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
            gateway.delete(message.messageId)
            return read.asFailure()
        }
        val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, normalized, message.messageId)
        when (val written = index.write(rotated, snapshot.messageId)) {
            is CloudResult.Failure -> {
                gateway.delete(message.messageId)
                return written
            }

            is CloudResult.Success -> dropped?.let { old -> gateway.delete(old) }
        }

        val created = CloudSession(
            username = normalized,
            passwordHash = hash,
            syncCode = message.messageId,
        )
        sessions.save(created)
        // The web performs the first real backup right after registering; its failure must not fail
        // the registration itself, because the account and the index already exist.
        backups.backupNow()
        return CloudResult.Success(sessions.current() ?: created)
    }

    override suspend fun login(
        username: String,
        password: String,
        syncCode: Long?,
    ): CloudResult<CloudSession> {
        if (password.isEmpty()) {
            return CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "يرجى إدخال كلمة المرور")
        }
        val normalized = username.trim()
        val hash = WebPasswordHasher.hash(password)
        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
            ?: return indexRead.asFailure()

        val known = WebIndexCodec.current(snapshot.entries, normalized)
        var code = syncCode ?: known
            ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)

        var verification = documents.fetch(code)
        if (verification is CloudResult.Failure && verification.reason == CloudFailure.NOT_FOUND && known != null) {
            // The client's code is stale — the same automatic recovery the web performs.
            code = known
            verification = documents.fetch(code)
        }
        val payload = (verification as? CloudResult.Success)?.value
            ?: return verification.asFailure()

        val profile = profileOf(payload)
        val storedHash = (profile?.get("passwordHash") as? JsonPrimitive)?.content
        if (storedHash != hash) {
            return CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "كلمة المرور غير صحيحة")
        }

        val session = CloudSession(
            username = normalized,
            passwordHash = hash,
            syncCode = code,
            profileImage = (profile.get("profileImage") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
        )
        sessions.save(session)
        // A restore failure leaves the user signed in, exactly like the web: the session is valid,
        // and the settings screen offers an explicit retry.
        backups.restore()
        return CloudResult.Success(session)
    }

    override suspend fun logout() {
        sessions.clear()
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

    private fun profileOf(payload: String): JsonObject? = runCatching {
        (json.parseToJsonElement(payload) as? JsonObject)?.get("_profile") as? JsonObject
    }.getOrNull()
}
