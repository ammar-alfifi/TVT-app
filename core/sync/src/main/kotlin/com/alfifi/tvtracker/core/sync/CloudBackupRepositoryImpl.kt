package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.webimport.SharedDocumentScope
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber
import java.security.SecureRandom
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted backup upload/restore and public share-file management in Google Drive.
 *
 * Behaviour preserved from the previous transport:
 * - **Last write wins.** A restore applies every key the payload carries (REPLACE_EXISTING).
 * - **No upload after a failed restore**, no upload of an empty payload, restore and backup are
 *   serialized by one mutex and a restoring flag.
 * - **The new file is verified before the old backup is trimmed** (latest 3 kept).
 * New guarantees: the private `TVT Backups` folder is never shared; each public link points at its
 * own encrypted file in `TVT Shares` with anyone/reader + `allowFileDiscovery=false`.
 */
@Singleton
@Suppress("ReturnCount", "TooManyFunctions", "CyclomaticComplexMethod")
class CloudBackupRepositoryImpl @Inject constructor(
    private val sessions: SessionStorage,
    private val settings: SyncSettingsSource,
    private val gateway: GoogleDriveGateway,
    private val profiles: ProfileHeaderStore,
    private val exportRepository: WebExportRepository,
    private val importRepository: WebImportRepository,
) : CloudBackupRepository {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val random = SecureRandom()

    @Volatile
    private var restoring = false

    override val lastBackupAt: Flow<Long?> = sessions.lastBackupAt

    override suspend fun backupNow(): CloudResult<BackupReceipt> {
        if (restoring) {
            return CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
        }
        return mutex.withLock {
            if (restoring) {
                return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            }
            val session = when (val ready = readySession()) {
                is CloudResult.Failure -> return@withLock ready
                is CloudResult.Success -> ready.value
            }
            val raw = when (val built = buildCurrentPayload(session)) {
                is CloudResult.Failure -> return@withLock built
                is CloudResult.Success -> built.value
            }
            val shares = CloudShareTokens.sharesOf(raw)
                ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            val now = Instant.now()
            val (pruned, expiredFiles) = CloudShareTokens.pruneExpired(shares, now)
            val payload = when (val merged = mergeShares(raw, pruned)) {
                is CloudResult.Failure -> return@withLock merged
                is CloudResult.Success -> merged.value
            }
            when (val uploaded = upload(session, payload, now)) {
                is CloudResult.Failure -> uploaded
                is CloudResult.Success -> {
                    expiredFiles.forEach { fileId -> deleteShareFileQuietly(fileId) }
                    CloudResult.Success(uploaded.value)
                }
            }
        }
    }

    override suspend fun restore(): CloudResult<RestoreReceipt> = mutex.withLock {
        val session = when (val ready = readySession()) {
            is CloudResult.Failure -> return@withLock ready
            is CloudResult.Success -> ready.value
        }
        restoring = true
        try {
            val payload = when (val fetched = fetchOwnPayload(session)) {
                is CloudResult.Failure -> return@withLock fetched
                is CloudResult.Success -> fetched.value
            }
            if (!ownsPayload(payload, session)) {
                return@withLock CloudResult.Failure(CloudFailure.ACCOUNT_MISMATCH)
            }
            val report = importRepository.import(
                payload = payload,
                source = WebImportSource.BACKUP_FILE,
                mode = WebImportMode.REPLACE_EXISTING,
            ) ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
            rememberPendingPayload(payload)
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

    override suspend fun publishProfileShare(
        scope: ProfileShareScope,
        rotate: Boolean,
    ): CloudResult<String> = mutex.withLock {
        val session = when (val ready = readySession()) {
            is CloudResult.Failure -> return@withLock ready
            is CloudResult.Success -> ready.value
        }
        if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
        val current = fetchOwnPayload(session)
        val shares = when (val read = CloudShareTokens.sharesOf(current)) {
            is CloudResult.Failure -> return@withLock read
            is CloudResult.Success -> read.value
        }
        val (token, withToken) = CloudShareTokens.withToken(shares, scope, rotate, Instant.now())
        val snapshotText = SharedDocumentScope.profile(
            (current as CloudResult.Success).value,
            noLists = scope.nolists,
        ) ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val grant = CloudShareTokens.grantFor(withToken, token)
            ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val sealed = CloudBackupCrypto.sealShare(
            CloudBackupCrypto.ShareSnapshot(
                text = snapshotText,
                noLists = scope.nolists,
                expiresAt = grant.expiresAt,
            ),
            token,
        )
        publishFile(
            session = session,
            sharesWithToken = withToken,
            token = token,
            existingFileId = CloudShareTokens.fileIdOf(withToken, token),
            sealed = sealed,
            link = { fileId -> AppLinks.share(fileId, token) },
            removedFileIds = if (rotate) {
                CloudShareTokens.fileIdsForScope(shares, scope)
            } else {
                emptyList()
            },
        )
    }

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
        mutex.withLock {
            val session = when (val ready = readySession()) {
                is CloudResult.Failure -> return@withLock ready
                is CloudResult.Success -> ready.value
            }
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val current = fetchOwnPayload(session)
            val shares = when (val read = CloudShareTokens.sharesOf(current)) {
                is CloudResult.Failure -> return@withLock read
                is CloudResult.Success -> read.value
            }
            val remaining = CloudShareTokens.withoutScope(shares, scope)
            if (remaining == shares) return@withLock CloudResult.Success(Unit)
            val removed = CloudShareTokens.fileIdsForScope(shares, scope)
            when (val uploaded = uploadWithShares(session, remaining)) {
                is CloudResult.Failure -> uploaded
                is CloudResult.Success -> {
                    removed.forEach { deleteShareFileQuietly(it) }
                    CloudResult.Success(Unit)
                }
            }
        }

    override suspend fun publishListShare(
        listName: String,
        listId: String?,
        rotate: Boolean,
    ): CloudResult<String> = mutex.withLock {
        val session = when (val ready = readySession()) {
            is CloudResult.Failure -> return@withLock ready
            is CloudResult.Success -> ready.value
        }
        if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
        val currentResult = fetchOwnPayload(session)
        val shares = when (val read = CloudShareTokens.sharesOf(currentResult)) {
            is CloudResult.Failure -> return@withLock read
            is CloudResult.Success -> read.value
        }
        val (token, withToken) = CloudShareTokens.withListToken(
            shares,
            listName,
            listId,
            rotate,
            Instant.now(),
        )
        val snapshotText = SharedDocumentScope.onlyList(
            (currentResult as CloudResult.Success).value,
            listName,
            listId,
        ) ?: return@withLock CloudResult.Failure(CloudFailure.NOT_FOUND, "القائمة لم تعد موجودة")
        val grant = CloudShareTokens.grantFor(withToken, token)
            ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val sealed = CloudBackupCrypto.sealShare(
            CloudBackupCrypto.ShareSnapshot(
                text = snapshotText,
                noLists = false,
                listName = grant.listName,
                listId = grant.listId,
                expiresAt = grant.expiresAt,
            ),
            token,
        )
        publishFile(
            session = session,
            sharesWithToken = withToken,
            token = token,
            existingFileId = CloudShareTokens.fileIdOf(withToken, token),
            sealed = sealed,
            link = { fileId -> AppLinks.share(fileId, token) },
            removedFileIds = if (rotate) {
                CloudShareTokens.fileIdsForList(shares, listName, listId)
            } else {
                emptyList()
            },
        )
    }

    override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> =
        mutex.withLock {
            val session = when (val ready = readySession()) {
                is CloudResult.Failure -> return@withLock ready
                is CloudResult.Success -> ready.value
            }
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val current = fetchOwnPayload(session)
            val shares = when (val read = CloudShareTokens.sharesOf(current)) {
                is CloudResult.Failure -> return@withLock read
                is CloudResult.Success -> read.value
            }
            val remaining = CloudShareTokens.withoutList(shares, listName, listId)
            if (remaining == shares) return@withLock CloudResult.Success(Unit)
            val removed = CloudShareTokens.fileIdsForList(shares, listName, listId)
            when (val uploaded = uploadWithShares(session, remaining)) {
                is CloudResult.Failure -> uploaded
                is CloudResult.Success -> {
                    removed.forEach { deleteShareFileQuietly(it) }
                    CloudResult.Success(Unit)
                }
            }
        }

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        mutex.withLock {
            val session = when (val ready = readySession()) {
                is CloudResult.Failure -> return@withLock ready
                is CloudResult.Success -> ready.value
            }
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val current = fetchOwnPayload(session)
            val shares = when (val read = CloudShareTokens.sharesOf(current)) {
                is CloudResult.Failure -> return@withLock read
                is CloudResult.Success -> read.value
            }
            CloudResult.Success(CloudShareTokens.infos(shares))
        }

    override suspend fun fetchPublicDocument(
        fileId: String,
        token: String,
    ): CloudResult<PublicProfileDocument> {
        val downloaded = when (val body = gateway.publicDownload(fileId)) {
            is CloudResult.Failure -> return body
            is CloudResult.Success -> body.value
        }
        val share = CloudBackupCrypto.openShare(downloaded, token)
            ?: return CloudResult.Failure(CloudFailure.INVALID_SHARE, "الرابط غير صالح أو أُلغي")
        return CloudResult.Success(
            PublicProfileDocument(
                text = share.text,
                noLists = share.noLists,
                listName = share.listName,
                listId = share.listId,
            ),
        )
    }

    private suspend fun publishFile(
        session: CloudSession,
        sharesWithToken: JsonObject,
        token: String,
        existingFileId: String?,
        sealed: String,
        link: (String) -> String,
        removedFileIds: List<String>,
    ): CloudResult<String> {
        val bytes = sealed.toByteArray(Charsets.UTF_8)
        var createdFile = false
        val fileId: String
        var sharesFinal = sharesWithToken
        if (existingFileId != null) {
            when (val updated = gateway.updateShareFile(existingFileId, bytes)) {
                is CloudResult.Failure -> return updated
                is CloudResult.Success -> fileId = existingFileId
            }
        } else {
            val name = "tvt-share-${randomToken(6)}.tvt"
            when (val created = gateway.createShareFile(session.sharesFolderId, name, bytes)) {
                is CloudResult.Failure -> return created
                is CloudResult.Success -> {
                    fileId = created.value
                    createdFile = true
                }
            }
            sharesFinal = CloudShareTokens.withFileId(sharesWithToken, token, fileId)
        }
        val uploaded = uploadWithShares(session, sharesFinal)
        if (uploaded is CloudResult.Failure) {
            if (createdFile) deleteShareFileQuietly(fileId)
            return uploaded
        }
        removedFileIds.distinct().filter { it != fileId }.forEach { deleteShareFileQuietly(it) }
        return CloudResult.Success(link(fileId))
    }

    private suspend fun uploadWithShares(
        session: CloudSession,
        shares: JsonObject,
    ): CloudResult<Unit> {
        val built = buildCurrentPayload(session, shares)
        val payload = when (built) {
            is CloudResult.Failure -> return built
            is CloudResult.Success -> built.value
        }
        return when (val uploaded = upload(session, payload, Instant.now())) {
            is CloudResult.Success -> {
                rememberPendingPayload(payload)
                CloudResult.Success(Unit)
            }
            is CloudResult.Failure -> uploaded
        }
    }

    private suspend fun buildCurrentPayload(
        session: CloudSession,
        shares: JsonObject? = null,
    ): CloudResult<String> {
        val hasProfile = session.profileImageSet
        val base = exportRepository.exportBackup() ?: if (hasProfile) {
            WebPayloadSupport.emptyBackup()
        } else {
            return CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
        }
        if (!WebPayloadSupport.isUploadable(base) && !hasProfile) {
            return CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
        }
        val merged = WebPayloadSupport.merge(base, extraKeys(session))
            ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val carried = WebPayloadSupport.carryOver(merged, sessions.pendingPayload()) ?: merged
        val payload = if (shares == null) {
            carried
        } else {
            WebPayloadSupport.merge(carried, mapOf(CloudShareTokens.SHARES_KEY to shares))
                ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        }
        return CloudResult.Success(sanitizeForUpload(payload))
    }

    private suspend fun mergeShares(payload: String, shares: JsonObject): CloudResult<String> =
        WebPayloadSupport.merge(payload, mapOf(CloudShareTokens.SHARES_KEY to shares))
            ?.let { CloudResult.Success(sanitizeForUpload(it)) }
            ?: CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)

    private suspend fun upload(
        session: CloudSession,
        payload: String,
        now: Instant,
    ): CloudResult<BackupReceipt> {
        val stamp = now.toEpochMilli()
        val sanitized = sanitizeForUpload(payload)
        val key = CloudBackupCrypto.decodeKey(session.encryptionKey)
            ?: return CloudResult.Failure(CloudFailure.NOT_CONFIGURED)
        val salt = CloudBackupCrypto.decode(session.keySalt)
            ?: return CloudResult.Failure(CloudFailure.NOT_CONFIGURED)
        val iterations = session.iterations.takeIf { it > 0 } ?: CloudBackupCrypto.ITERATIONS
        val sealed = CloudBackupCrypto.seal(sanitized, key, session.backupId, salt, iterations)
        val bytes = sealed.toByteArray(Charsets.UTF_8)
        val name = "tvt-backup-$stamp-${randomToken(4)}.tvt"
        val uploaded = when (
            val result = gateway.uploadBackup(session.backupsFolderId, name, bytes)
        ) {
            is CloudResult.Failure -> return result
            is CloudResult.Success -> result.value
        }
        when (val verified = gateway.verifyBackupFile(uploaded.id, bytes.size)) {
            is CloudResult.Failure -> {
                deleteBackupQuietly(uploaded.id)
                return verified
            }
            is CloudResult.Success -> Unit
        }
        sessions.updateDriveState(
            backupsFolderId = session.backupsFolderId,
            sharesFolderId = session.sharesFolderId,
            latestFileId = uploaded.id,
        )
        if (sessions.current()?.accountBinding == session.accountBinding) {
            sessions.markBackedUp(stamp)
        }
        trimBackups(session.backupsFolderId, uploaded.id)
        updateLiveShareFiles(sanitized, now)
        return CloudResult.Success(
            BackupReceipt(fileId = uploaded.id, byteSize = bytes.size, syncedAt = stamp),
        )
    }

    private suspend fun trimBackups(folderId: String, keepFileId: String) {
        val files = when (val listed = gateway.listBackupFiles(folderId)) {
            is CloudResult.Failure -> return
            is CloudResult.Success -> listed.value
        }
        if (files.size <= MAX_BACKUPS) return
        val kept = files.sortedWith(
            compareByDescending<com.alfifi.tvtracker.core.network.model.DriveFile> {
                it.id == keepFileId
            }.thenByDescending { it.createdTime.orEmpty() }.thenByDescending { it.id },
        ).take(MAX_BACKUPS).map { it.id }.toSet()
        files.filter { it.id !in kept }.forEach { file -> deleteBackupQuietly(file.id) }
    }

    private suspend fun updateLiveShareFiles(payload: String, now: Instant) {
        val grants = CloudShareTokens.liveGrants(payload, now)
        grants.forEach { grant ->
            val fileId = grant.fileId ?: return@forEach
            val scoped = scopedTextFor(payload, grant) ?: return@forEach
            val sealed = CloudBackupCrypto.sealShare(
                CloudBackupCrypto.ShareSnapshot(
                    text = scoped,
                    noLists = grant.noLists,
                    listName = grant.listName,
                    listId = grant.listId,
                    expiresAt = grant.expiresAt,
                ),
                grant.token,
            )
            val result = gateway.updateShareFile(fileId, sealed.toByteArray(Charsets.UTF_8))
            if (result is CloudResult.Failure) {
                Timber.w("share file update failed: %s", result.reason)
            }
        }
    }

    private fun scopedTextFor(payload: String, grant: CloudShareTokens.ShareGrant): String? =
        when (grant.kind) {
            CloudShareTokens.ShareGrant.Kind.PROFILE ->
                SharedDocumentScope.profile(payload, noLists = grant.noLists)
            CloudShareTokens.ShareGrant.Kind.LIST ->
                grant.listName?.let { name -> SharedDocumentScope.onlyList(payload, name, grant.listId) }
        }

    private suspend fun fetchOwnPayload(session: CloudSession): CloudResult<String> {
        var fileId = session.latestFileId
        if (fileId == null) {
            val latest = gateway.latestBackup(session.backupsFolderId)
            fileId = (latest as? CloudResult.Success)?.value?.id
        }
        if (fileId == null) return CloudResult.Failure(CloudFailure.NOT_FOUND)
        val sealed = when (val downloaded = gateway.downloadBackup(fileId)) {
            is CloudResult.Failure -> return downloaded
            is CloudResult.Success -> downloaded.value
        }
        val envelope = CloudBackupCrypto.parse(sealed)
            ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val key = CloudBackupCrypto.decodeKey(session.encryptionKey)
            ?: return CloudResult.Failure(CloudFailure.NOT_CONFIGURED)
        val opened = CloudBackupCrypto.open(envelope, key)
            ?: return CloudResult.Failure(CloudFailure.INVALID_PASSWORD, "تعذّر فتح النسخة المشفّرة")
        return CloudResult.Success(opened)
    }

    private suspend fun readySession(): CloudResult<CloudSession> {
        val session = sessions.current()
            ?: return CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        if (!session.isConnected) return CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        if (session.needsReconnect) return CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
        if (!session.isConfigured) return CloudResult.Failure(CloudFailure.NOT_CONFIGURED)
        return CloudResult.Success(session)
    }

    private suspend fun extraKeys(session: CloudSession): Map<String, kotlinx.serialization.json.JsonElement> {
        val pending = sessions.pendingPayload()
        val stored = pending
            ?.let { raw -> runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
            .orEmpty()
        val carriedImage = pending?.let { WebPayloadSupport.cloudProfile(it)?.imageUrl }
        val localProfile = profiles.profile.first()
        val rawImage = when {
            session.profileImageSet -> session.profileImage
            carriedImage != null -> carriedImage
            else -> localProfile.imageUrl
        }
        val includeImage = session.profileImageSet || carriedImage != null || localProfile.imageUrl != null
        val image = portableCloudImage(rawImage, session)
        val displayName = localProfile.displayName.takeIf { it.isNotBlank() }
            ?: session.displayName.takeIf { it.isNotBlank() }
            ?: DEFAULT_PROFILE_NAME
        val extra: MutableMap<String, kotlinx.serialization.json.JsonElement> = stored.toMutableMap()
        extra[PROFILE_KEY] = WebPayloadSupport.profile(
            username = displayName,
            profileImage = image,
            updatedAt = Instant.now().toString(),
            includeProfileImage = includeImage,
            accountBinding = session.accountBinding,
        )
        extra.remove("cloud_password_hash")
        if (includeImage) {
            extra["cloud_profile_image"] = JsonPrimitive(image.orEmpty())
        } else {
            extra.remove("cloud_profile_image")
        }
        val current = settings.snapshot()
        extra["theme"] = JsonPrimitive(current.theme)
        extra["animationsEnabled"] = JsonPrimitive("true")
        extra["language_settings_changed"] = JsonPrimitive("true")
        extra["titleLanguage"] = JsonPrimitive(current.titleLanguage)
        extra["posterLanguage"] = JsonPrimitive(current.posterLanguage)
        extra["personalRatingScale"] = JsonPrimitive(WEB_RATING_SCALE.toString())
        return extra
    }

    /**
     * Converts a legacy/remote avatar link into bytes before it enters the encrypted payload.
     * The downloaded local copy replaces the device header too, so both the backup and this
     * device keep the picture after the original link disappears. A link that cannot be
     * fetched right now falls back to itself rather than blocking the whole backup.
     */
    private suspend fun portableCloudImage(raw: String?, session: CloudSession): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return raw
        if (!value.startsWith("https://") && !value.startsWith("file://")) return value
        val prepared = runCatchingCancellable { profiles.prepareProfileImage(value) }.getOrNull()
            ?: return value.takeIf { it.startsWith("https://") }
        // The backup still carries the portable bytes even if either local persistence fails.
        runCatchingCancellable { profiles.setProfile(prepared.localImage) }
        if (session.isConnected) {
            runCatchingCancellable { sessions.updateProfileImage(prepared.cloudImage) }
        }
        return prepared.cloudImage
    }

    private fun sanitizeForUpload(payload: String): String {
        val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return payload
        val cleaned = root.toMutableMap()
        var changed = cleaned.remove("cloud_password_hash") != null
        if (cleaned.remove("cloud_username") != null) changed = true
        val profile = cleaned[PROFILE_KEY] as? JsonObject
        if (profile != null && profile.containsKey("passwordHash")) {
            val stripped = profile.toMutableMap()
            stripped.remove("passwordHash")
            cleaned[PROFILE_KEY] = JsonObject(stripped)
            changed = true
        }
        return if (changed) JsonObject(cleaned).toString() else payload
    }

    private suspend fun rememberPendingPayload(payload: String) {
        runCatching { sessions.savePendingPayload(payload) }
            .onFailure { error ->
                if (error is CancellationException) throw error
            }
    }

    private fun ownsPayload(payload: String, session: CloudSession): Boolean {
        val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return false
        val profile = root[PROFILE_KEY] as? JsonObject ?: return false
        val binding = (profile["accountBinding"] as? JsonPrimitive)?.content
        return binding == session.accountBinding
    }

    private suspend fun deleteBackupQuietly(fileId: String) {
        val result = gateway.deleteFile(fileId)
        if (result is CloudResult.Failure) Timber.w("backup delete failed: %s", result.reason)
    }

    private suspend fun deleteShareFileQuietly(fileId: String) {
        val result = gateway.deleteFile(fileId)
        if (result is CloudResult.Failure) Timber.w("share file delete failed: %s", result.reason)
    }

    private fun randomToken(chars: Int): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        return buildString {
            repeat(chars) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    private companion object {
        const val PROFILE_KEY = "_profile"
        const val WEB_RATING_SCALE = 10
        const val MAX_BACKUPS = 3
    }
}
