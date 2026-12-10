package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uploads and restores the account's document, mirroring `backup()` and `restore()` exactly.
 *
 * Two behaviours are inherited on purpose:
 * - **Last write wins.** A restore applies every key the payload carries; there is no `updatedAt`
 *   merge, because a merge would make the phone and the web diverge after an offline session.
 * - **The index is updated before the new sync code is trusted.** If the index write fails, the
 *   freshly uploaded document is deleted and the old code stays, so a failed rotation can never
 *   orphan the account.
 */
@Singleton
@Suppress("ReturnCount") // every failure is a typed answer, so guard clauses read better than nesting.
class CloudBackupRepositoryImpl @Inject constructor(
    private val sessions: SessionStorage,
    private val settings: SyncSettingsSource,
    private val gateway: TelegramGateway,
    private val index: CloudIndex,
    private val documents: CloudDocuments,
    private val exportRepository: WebExportRepository,
    private val importRepository: WebImportRepository,
) : CloudBackupRepository {

    private val mutex = Mutex()

    @Volatile
    private var restoring = false

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override val lastBackupAt: Flow<Long?> = sessions.lastBackupAt

    override suspend fun backupNow(): CloudResult<BackupReceipt> {
        if (restoring) {
            return CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
        }
        return mutex.withLock {
            if (restoring) {
                return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            }
            // Re-read inside the lock: an account switch while this call waited must not let
            // the captured session upload (or stamp its sync code) under the new account.
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            val hasProfile = session.profileImageSet
            val base = exportRepository.exportBackup() ?: if (hasProfile) {
                WebPayloadSupport.emptyBackup()
            } else {
                return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            }
            // The web's gate runs on the user's own keys *before* `_profile` is appended
            // (`js/database.js:660-681`); checking after the merge would always pass. An avatar
            // is account data too, so a profile-only account still has something worth restoring.
            if (!WebPayloadSupport.isUploadable(base) && !hasProfile) {
                return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            }
            val merged = WebPayloadSupport.merge(base, extraKeys(session))
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            // The document that was restored still owns the fields the app cannot model (web-only
            // list flags, custom posters, notification scan progress). Carry them onto this upload
            // so an app session cannot clear them on the web.
            val payload = WebPayloadSupport.carryOver(merged, sessions.pendingPayload()) ?: merged
            upload(session, payload)
        }
    }

    override suspend fun restore(): CloudResult<RestoreReceipt> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            restoring = true
            try {
                // A failed fetch is not a missing backup: NETWORK/429 must offer a retry, and only
                // NOT_FOUND may tell the user their account has no document.
                val fetched = documents.fetch(session.syncCode)
                val payload = (fetched as? CloudResult.Success)?.value
                    ?: return@withLock fetched.asFailure()
                // Ownership: the settings retry path must never apply another account's
                // document (a stale/cross-account sync code) over the local library.
                if (!ownsPayload(payload, session.username)) {
                    return@withLock CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS)
                }
                val report = importRepository.import(
                    payload = payload,
                    source = WebImportSource.BACKUP_FILE,
                    mode = WebImportMode.REPLACE_EXISTING,
                ) ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
                rememberRestoredDocument(payload)
                CloudResult.Success(
                    RestoreReceipt(
                        lists = report.listsCreated + report.listsMerged,
                        items = report.itemsImported,
                        titles = report.titlesImported,
                        restoredAt = System.currentTimeMillis(),
                    ),
                )
            } finally {
                restoring = false
            }
        }
    }

    /**
     * Publishes the web's shared-profile link. The recipient's page reads the account document, so
     * the payload is uploaded first: a share tap must show the ratings, likes and lists as they are
     * now, not as they were at the last scheduled backup.
     */
    @Suppress("CyclomaticComplexMethod") // one publish pass: fetch, tokens, upload
    override suspend fun publishProfileShare(): CloudResult<String> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val base = exportRepository.exportBackup()
                ?: return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            if (!WebPayloadSupport.isUploadable(base)) {
                return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            }
            // The tokens live in the document, not in this app: read them back so publishing a
            // link never invalidates the ones already shared.
            val fetched = documents.fetch(session.syncCode)
            val document = (fetched as? CloudResult.Success)?.value
                ?: return@withLock fetched.asFailure()
            val shares = shareTokensOf(document)
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            val token = profileTokenOf(shares) ?: UUID.randomUUID().toString()
            val sharesWithToken = if (shares.containsKey(token)) {
                shares
            } else {
                JsonObject(shares + (token to newProfileToken()))
            }
            val merged = WebPayloadSupport.merge(base, extraKeys(session))
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            val carried = WebPayloadSupport.carryOver(merged, sessions.pendingPayload()) ?: merged
            // Applied after the carry-over: that step restores the *previous* document's copy of
            // this key, which would drop the token published now.
            val payload = WebPayloadSupport.merge(carried, mapOf(SHARES_KEY to sharesWithToken))
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            when (val uploaded = upload(session, payload)) {
                is CloudResult.Success -> {
                    runCatching { sessions.savePendingPayload(payload) }
                        .onFailure { error ->
                            if (error is kotlinx.coroutines.CancellationException) throw error
                        }
                    CloudResult.Success(AppLinks.cloudProfile(session.username, token))
                }
                is CloudResult.Failure -> uploaded
            }
        }
    }

    /** The document's `_shareTokens`; the web stores it as an object, older copies as a string. */
    private fun shareTokensOf(document: String): JsonObject? {
        val root = runCatching { json.parseToJsonElement(document) as? JsonObject }.getOrNull()
            ?: return null
        return when (val raw = root[SHARES_KEY]) {
            null -> JsonObject(emptyMap())
            is JsonObject -> raw
            is JsonPrimitive -> if (raw.isString) {
                runCatching { json.parseToJsonElement(raw.content) as? JsonObject }.getOrNull()
            } else {
                null
            }
            else -> null
        }
    }

    private fun profileTokenOf(shares: JsonObject): String? = shares.entries
        .firstOrNull { (_, entry) ->
            ((entry as? JsonObject)?.get("type") as? JsonPrimitive)?.content == SHARE_TYPE_PROFILE
        }
        ?.key

    private fun newProfileToken(): JsonObject = buildJsonObject {
        put("type", SHARE_TYPE_PROFILE)
        // Lists are part of what the user wants to share; the web's flag only ever removes them.
        put("nolists", false)
        put("createdAt", Instant.now().toString())
    }

    private suspend fun upload(
        session: CloudSession,
        payload: String,
    ): CloudResult<BackupReceipt> {
        val stamp = System.currentTimeMillis()
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val upload = gateway.upload(
            fileName = "backup_${session.username.replace(Regex("[^A-Za-z0-9_-]"), "_")}_$stamp.json",
            bytes = bytes,
            caption = caption(session.username, stamp),
        )
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()

        val indexRead = index.read()
        val snapshot = (indexRead as? CloudResult.Success)?.value
        if (snapshot == null) {
            gateway.deleteLogged(message.messageId)
            return indexRead.asFailure()
        }
        val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, session.username, message.messageId)
        return when (val written = index.write(rotated, snapshot.messageId)) {
            is CloudResult.Success -> {
                sessions.updateSyncCodeFor(session.username, message.messageId)
                if (sessions.current()?.username == session.username) {
                    sessions.markBackedUp(stamp)
                }
                dropped?.let { old ->
                    // A concurrent rotation may have re-pointed the index at this document:
                    // deleting it then would strand that account. Re-read before deleting.
                    val current = (index.read() as? CloudResult.Success)?.value
                    if (current?.entries?.get(session.username)?.contains(old) != true) {
                        gateway.deleteLogged(old)
                    }
                }
                CloudResult.Success(
                    BackupReceipt(messageId = message.messageId, byteSize = bytes.size, syncedAt = stamp),
                )
            }

            is CloudResult.Failure -> {
                // The index still points at the previous document; the new one must not linger.
                gateway.deleteLogged(message.messageId)
                written
            }
        }
    }

    /**
     * Everything the app does not model, plus the three session keys the web's own backup carries.
     * Without this a restore followed by an upload would drop the user's web settings.
     */
    private suspend fun extraKeys(session: CloudSession): Map<String, JsonElement> {
        val pending = sessions.pendingPayload()
        val stored = pending
            ?.let { raw -> runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
            .orEmpty()
        val carriedImage = pending?.let { WebPayloadSupport.cloudProfile(it)?.imageUrl }
        val image = if (session.profileImageSet) session.profileImage else carriedImage
        val includeImage = session.profileImageSet || carriedImage != null
        val extra: MutableMap<String, JsonElement> = stored.toMutableMap()
        extra[PROFILE_KEY] = WebPayloadSupport.profile(
            username = session.username,
            passwordHash = session.passwordHash,
            profileImage = image,
            updatedAt = Instant.now().toString(),
            includeProfileImage = includeImage,
        )
        extra["cloud_username"] = JsonPrimitive(session.username)
        extra["cloud_password_hash"] = JsonPrimitive(session.passwordHash)
        if (includeImage) {
            extra["cloud_profile_image"] = JsonPrimitive(image.orEmpty())
        } else {
            // No local avatar choice and no restored value: omitting the keys is the only safe
            // answer. A blank here would erase an avatar the user may have set later on the web.
            extra.remove("cloud_profile_image")
        }
        // The settings screen writes these keys, and the web reads them from the same backup, so a
        // change made here has to travel in the document — not stay in this app's DataStore.
        val current = settings.snapshot()
        extra["theme"] = JsonPrimitive(current.theme)
        // The web has its own motion switch; the app shows animations, so the flag it reads back
        // from the same document must say so.
        extra["animationsEnabled"] = JsonPrimitive("true")
        extra["language_settings_changed"] = JsonPrimitive("true")
        extra["titleLanguage"] = JsonPrimitive(current.titleLanguage)
        extra["posterLanguage"] = JsonPrimitive(current.posterLanguage)
        extra["personalRatingScale"] = JsonPrimitive(WEB_RATING_SCALE.toString())
        return extra
    }

    /**
     * Keeps the whole restored document, not only its unmodelled keys: list layout flags, custom
     * posters and notification scan progress are modelled keys the app's database cannot hold, and
     * `WebPayloadSupport.carryOver` needs their original values on the next upload.
     */
    private suspend fun rememberRestoredDocument(payload: String) {
        // Best-effort, like the publish path above: the import has already replaced the
        // library by the time this runs, so a DataStore failure here must not escape as an
        // exception and turn a successful restore into a reported failure. The cost of
        // losing the pending copy is only the unmodelled keys on the next upload.
        runCatching { sessions.savePendingPayload(payload) }
            .onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
            }
    }

    private fun caption(username: String, stamp: Long): String {
        val date = Instant.ofEpochMilli(stamp).toString()
        return "حساب: ${username.replace('\n', ' ')}\nالتاريخ: $date"
    }

    /** The payload's `_profile.username` (or legacy `cloud_username`) matches [username]. */
    private fun ownsPayload(payload: String, username: String): Boolean {
        val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return false
        val profile = root[PROFILE_KEY] as? JsonObject
        val owner = (profile?.get("username") as? JsonPrimitive)?.content
            ?: (root["cloud_username"] as? JsonPrimitive)?.content
            ?: return false
        return owner == username
    }

    private companion object {
        const val PROFILE_KEY = "_profile"

        /** The web's share-token map, keyed by the token the public link carries. */
        const val SHARES_KEY = "_shareTokens"
        const val SHARE_TYPE_PROFILE = "profile"

        /** The web's 0-10 scale; the app only ever stores ratings out of ten. */
        const val WEB_RATING_SCALE = 10
    }
}
