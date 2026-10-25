package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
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
        val session = sessions.current()
            ?: return CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        if (restoring) {
            return CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
        }
        return mutex.withLock {
            if (restoring) {
                return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            }
            val base = exportRepository.exportBackup()
                ?: return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            // The web's gate runs on the user's own keys *before* `_profile` is appended
            // (`js/database.js:660-681`); checking after the merge would always pass.
            if (!WebPayloadSupport.isUploadable(base)) {
                return@withLock CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
            }
            val payload = WebPayloadSupport.merge(base, extraKeys(session))
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            upload(session, payload)
        }
    }

    override suspend fun restore(): CloudResult<RestoreReceipt> {
        val session = sessions.current()
            ?: return CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        return mutex.withLock {
            restoring = true
            try {
                val payload = (documents.fetch(session.syncCode) as? CloudResult.Success)?.value
                    ?: return@withLock CloudResult.Failure(CloudFailure.NOT_FOUND)
                val report = importRepository.import(
                    payload = payload,
                    source = WebImportSource.BACKUP_FILE,
                    mode = WebImportMode.REPLACE_EXISTING,
                ) ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
                rememberUnmodelledKeys(payload)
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

    private suspend fun upload(
        session: CloudSession,
        payload: String,
    ): CloudResult<BackupReceipt> {
        val stamp = System.currentTimeMillis()
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val upload = gateway.upload(
            fileName = "backup_${session.username}_$stamp.json",
            bytes = bytes,
            caption = caption(session.username, stamp),
        )
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()

        val snapshot = (index.read() as? CloudResult.Success)?.value
        if (snapshot == null) {
            gateway.delete(message.messageId)
            return CloudResult.Failure(CloudFailure.SERVER)
        }
        val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, session.username, message.messageId)
        return when (val written = index.write(rotated, snapshot.messageId)) {
            is CloudResult.Success -> {
                sessions.updateSyncCode(message.messageId)
                sessions.markBackedUp(stamp)
                dropped?.let { old -> gateway.delete(old) }
                CloudResult.Success(
                    BackupReceipt(messageId = message.messageId, byteSize = bytes.size, syncedAt = stamp),
                )
            }

            is CloudResult.Failure -> {
                // The index still points at the previous document; the new one must not linger.
                gateway.delete(message.messageId)
                written
            }
        }
    }

    /**
     * Everything the app does not model, plus the three session keys the web's own backup carries.
     * Without this a restore followed by an upload would drop the user's web settings.
     */
    private suspend fun extraKeys(session: CloudSession): Map<String, JsonElement> {
        val stored = sessions.pendingPayload()
            ?.let { raw -> runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
            .orEmpty()
        val extra: MutableMap<String, JsonElement> = stored.toMutableMap()
        extra[PROFILE_KEY] = WebPayloadSupport.profile(
            username = session.username,
            passwordHash = session.passwordHash,
            profileImage = session.profileImage,
            updatedAt = Instant.now().toString(),
        )
        extra["cloud_username"] = JsonPrimitive(session.username)
        extra["cloud_password_hash"] = JsonPrimitive(session.passwordHash)
        extra["cloud_profile_image"] = JsonPrimitive(session.profileImage.orEmpty())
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

    private suspend fun rememberUnmodelledKeys(payload: String) {
        val raw = WebPayloadSupport.rawOf(payload)
        sessions.savePendingPayload(JsonObject(raw).toString())
    }

    private fun caption(username: String, stamp: Long): String {
        val date = Instant.ofEpochMilli(stamp).toString()
        return "حساب: $username\nالتاريخ: $date"
    }

    private companion object {
        const val PROFILE_KEY = "_profile"

        /** The web's 0-10 scale; the app only ever stores ratings out of ten. */
        const val WEB_RATING_SCALE = 10
    }
}
