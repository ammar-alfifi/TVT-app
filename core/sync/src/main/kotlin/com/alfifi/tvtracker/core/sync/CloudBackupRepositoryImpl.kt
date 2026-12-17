package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.SharedDocumentScope
import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uploads and restores the account's document and publishes its share links, mirroring the web's
 * `backup()` and `restore()`.
 *
 * Two behaviours are inherited on purpose:
 * - **Last write wins.** A restore applies every key the payload carries; there is no `updatedAt`
 *   merge, because a merge would make the phone and the web diverge after an offline session.
 * - **The index is updated before the new sync code is trusted.** If the index write fails, the
 *   freshly uploaded document is deleted and the old code stays, so a failed rotation can never
 *   orphan the account.
 */
@Singleton
@Suppress("ReturnCount", "TooManyFunctions") // typed failures; one document pipeline over a shared mutex/upload path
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
    }

    /**
     * Publishes the web's shared-profile link. The recipient's page reads the account document, so
     * the payload is uploaded first: a share tap must show the ratings, likes and lists as they are
     * now, not as they were at the last scheduled backup.
     */
    @Suppress("CyclomaticComplexMethod") // one publish pass: fetch, tokens, upload
    override suspend fun publishProfileShare(scope: ProfileShareScope, rotate: Boolean): CloudResult<String> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            // The tokens live in the document, not in this app: read them back so publishing a
            // link never invalidates the ones already shared. Each scope owns its token, and a
            // rotation replaces only that scope's entry.
            val read = CloudShareTokens.sharesOf(documents.fetch(session.syncCode))
            val shares = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            val (token, sharesWithToken) = CloudShareTokens.withToken(shares, scope, rotate)
            when (val uploaded = uploadWithShares(session, sharesWithToken)) {
                is CloudResult.Success -> CloudResult.Success(AppLinks.cloudProfile(session.username, token))
                is CloudResult.Failure -> uploaded.asFailure()
            }
        }
    }

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val read = CloudShareTokens.sharesOf(documents.fetch(session.syncCode))
            val shares = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            val remaining = CloudShareTokens.withoutScope(shares, scope)
            if (remaining == shares) return@withLock CloudResult.Success(Unit)
            uploadWithShares(session, remaining)
        }
    }

    /**
     * Publishes the web's shared-list link: the same form as the profile link, but the token
     * reveals only the named list. Uploaded first like a profile publish.
     */
    @Suppress("CyclomaticComplexMethod") // one publish pass: fetch, tokens, upload
    override suspend fun publishListShare(listName: String, listId: String?, rotate: Boolean): CloudResult<String> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val read = CloudShareTokens.sharesOf(documents.fetch(session.syncCode))
            val shares = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            val (token, sharesWithToken) = CloudShareTokens.withListToken(shares, listName, listId, rotate)
            when (val uploaded = uploadWithShares(session, sharesWithToken)) {
                is CloudResult.Success -> CloudResult.Success(AppLinks.cloudProfile(session.username, token))
                is CloudResult.Failure -> uploaded.asFailure()
            }
        }
    }

    override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val read = CloudShareTokens.sharesOf(documents.fetch(session.syncCode))
            val shares = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            val remaining = CloudShareTokens.withoutList(shares, listName, listId)
            if (remaining == shares) return@withLock CloudResult.Success(Unit)
            uploadWithShares(session, remaining)
        }
    }

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> {
        return mutex.withLock {
            val session = sessions.current()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val read = CloudShareTokens.sharesOf(documents.fetch(session.syncCode))
            val shares = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            CloudResult.Success(CloudShareTokens.infos(shares))
        }
    }

    /**
     * The web's `fetchPublicData` transport, server for server: the pinned index names the
     * account's newest document, the fetch reads it, and only then does the token get checked
     * against that document's own `_shareTokens` — so a rotated or revoked link dies here
     * even though the URL still looks well-formed.
     */
    override suspend fun fetchPublicDocument(username: String, token: String): CloudResult<PublicProfileDocument> {
        return mutex.withLock {
            if (restoring) return@withLock CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS)
            val read = index.read()
            val snapshot = (read as? CloudResult.Success)?.value
                ?: return@withLock read.asFailure()
            val syncCode = snapshot.entries[username]?.firstOrNull()
                ?: return@withLock CloudResult.Failure(CloudFailure.NOT_FOUND, "المستخدم غير موجود")
            val fetched = documents.fetch(syncCode)
            val text = (fetched as? CloudResult.Success)?.value
                ?: return@withLock fetched.asFailure()
            val sharesResult = CloudShareTokens.sharesOf(CloudResult.Success(text))
            val shares = (sharesResult as? CloudResult.Success)?.value
                ?: return@withLock sharesResult.asFailure()
            val noLists = CloudShareTokens.noListsOf(shares, token)
            val listName = CloudShareTokens.listNameOf(shares, token)
            val listId = CloudShareTokens.listIdOf(shares, token)
            // Scope before returning: the caller never receives the raw account document, the
            // owner's password verifier/tokens, or content this token does not grant.
            when {
                noLists != null -> {
                    val scoped = SharedDocumentScope.profile(text, noLists = noLists)
                        ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
                    CloudResult.Success(
                        PublicProfileDocument(text = scoped, noLists = noLists),
                    )
                }
                listName != null -> {
                    val scoped = SharedDocumentScope.onlyList(text, listName, listId)
                        ?: return@withLock CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
                    CloudResult.Success(
                        PublicProfileDocument(
                            text = scoped,
                            noLists = false,
                            listName = listName,
                            listId = listId,
                        ),
                    )
                }
                else -> CloudResult.Failure(
                    CloudFailure.INVALID_CREDENTIALS,
                    "الرابط غير صالح أو أُلغي",
                )
            }
        }
    }

    /** Uploads the current document with [sharesWithToken] applied last, like every backup. */
    private suspend fun uploadWithShares(session: CloudSession, sharesWithToken: JsonObject): CloudResult<Unit> {
        val base = exportRepository.exportBackup()
            ?: return CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
        if (!WebPayloadSupport.isUploadable(base)) {
            return CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD)
        }
        val merged = WebPayloadSupport.merge(base, extraKeys(session))
            ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val carried = WebPayloadSupport.carryOver(merged, sessions.pendingPayload()) ?: merged
        // Applied after the carry-over: that step restores the *previous* document's copy of
        // this key, which would drop the token published now.
        val payload = WebPayloadSupport.merge(carried, mapOf(CloudShareTokens.SHARES_KEY to sharesWithToken))
            ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        return when (val uploaded = upload(session, payload)) {
            is CloudResult.Success -> {
                rememberPendingPayload(payload)
                CloudResult.Success(Unit)
            }
            is CloudResult.Failure -> uploaded.asFailure()
        }
    }

    /**
     * Final wire hygiene applied to every uploaded document (Phase 8e), in one place so the
     * scheduled backup and the publish/revoke uploads cannot drift apart:
     *
     * - the duplicated top-level `cloud_password_hash` is removed (the web never writes it and
     *   its login reads `_profile.passwordHash` only — see [extraKeys]);
     * - profile share tokens whose `expiresAt` is missing, unparsable or past are dropped.
     *   Non-profile entries are preserved untouched. When every token is dropped the map is
     *   emitted as an empty object `{}`: the web parses that cleanly (`database.js:449-456`
     *   takes the object branch with an empty map, and the lookup at `:457` then fails as
     *   invalid-link, exactly like a revoked token).
     *
     * Residual gap, deliberately documented rather than hidden: a token that expires *after*
     * the last upload stays web-valid until the next upload trims it, because tvt-web's
     * `fetchPublicData` checks only that the token key exists (`database.js:457`) and never
     * reads `expiresAt`. Trimming at write time narrows that window from "forever" to "until
     * the next backup"; closing it fully needs tvt-web to reject expired tokens at fetch
     * time — a coordinated Android + tvt-web change. On this client the 90-day expiry is
     * already enforced at fetch, reuse and status time (CloudShareTokens).
     */
    private fun sanitizeForUpload(payload: String): String {
        val root = runCatching { telegramJson.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return payload
        val cleaned = root.toMutableMap()
        var changed = cleaned.remove("cloud_password_hash") != null
        val shares = sharesObjectOf(root[CloudShareTokens.SHARES_KEY])
        if (shares != null) {
            val kept = shares.filterValues { entry -> !isExpiredShareToken(entry) }
            if (kept.size != shares.size) {
                cleaned[CloudShareTokens.SHARES_KEY] = JsonObject(kept)
                changed = true
            }
        }
        return if (changed) JsonObject(cleaned).toString() else payload
    }

    /** The `_shareTokens` map as an object, whether stored as one or as a JSON string. */
    private fun sharesObjectOf(raw: JsonElement?): JsonObject? = when (raw) {
        null -> null
        is JsonObject -> raw
        is JsonPrimitive -> if (raw.isString) {
            runCatching { telegramJson.parseToJsonElement(raw.content) as? JsonObject }.getOrNull()
        } else {
            null
        }

        else -> null
    }

    /** True for a share token Android already treats as dead: no/unparsable/past `expiresAt`. */
    private fun isExpiredShareToken(entry: JsonElement): Boolean {
        val token = entry as? JsonObject ?: return false
        val type = (token["type"] as? JsonPrimitive)?.content
        if (type != "profile" && type != "list") return false
        val expiresAt = (token["expiresAt"] as? JsonPrimitive)?.content
            ?.let { raw -> runCatching { Instant.parse(raw) }.getOrNull() }
        return expiresAt == null || !expiresAt.isAfter(Instant.now())
    }

    private suspend fun upload(
        session: CloudSession,
        payload: String,
    ): CloudResult<BackupReceipt> {
        val stamp = System.currentTimeMillis()
        val bytes = sanitizeForUpload(payload).toByteArray(Charsets.UTF_8)
        val upload = gateway.upload(
            fileName = "backup_${session.username.replace(UNSAFE_USERNAME_CHARS, "_")}_$stamp.json",
            bytes = bytes,
            caption = caption(session.username, stamp),
        )
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()

        // The backup document is uploaded once, above; index retries below rewrite only the
        // index, never the document. NOTE: registration (CloudAccountRepositoryImpl, out of
        // scope here) calls CloudIndex.write directly and inherits the fail-safe half of this
        // protocol automatically — write() now refuses to clobber a concurrent rotation and
        // returns the conflict failure instead of pinning stale entries. Only this caller adds
        // the merge-and-retry loop on top.
        return when (val written = writeIndexWithRetry(session.username, message.messageId)) {
            is CloudResult.Success -> {
                val dropped = written.value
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
     * Rotates the pinned index onto [messageId], merging onto a concurrent device's newer index
     * if one lands mid-write instead of overwriting it.
     *
     * [CloudIndex.write] detects the conflict (its pre-pin re-read no longer matches the snapshot
     * we based our rotation on) and refuses to pin, returning [INDEX_CHANGED_MESSAGE]. The loop
     * then re-reads the *latest* entries and rotates onto them: other usernames are carried over
     * untouched, and our message id is prepended to our own history (kept within
     * [WebIndexCodec.HISTORY], so both devices' ids survive and the longest-standing one is
     * collected exactly as in the single-device path).
     *
     * Boundary: [MAX_INDEX_ATTEMPTS] attempts cover a concurrent rotation landing mid-write.
     * Persistent contention beyond that fails explicitly with the conflict failure — the caller
     * deletes the backup document, the session sync code stays on the old code, and the pinned
     * index remains the concurrent device's version, never ours-clobbered. Any other failure
     * (unreadable index, failed pin, ...) is returned at once, exactly as before this loop.
     *
     * @return success carrying the dropped message id (to garbage-collect) of the winning attempt.
     */
    private suspend fun writeIndexWithRetry(
        username: String,
        messageId: Long,
    ): CloudResult<Long?> {
        var attempt = 0
        while (attempt < MAX_INDEX_ATTEMPTS) {
            attempt += 1
            val indexRead = index.read()
            val snapshot = (indexRead as? CloudResult.Success)?.value
                ?: return indexRead.asFailure()
            val (rotated, dropped) = WebIndexCodec.rotate(snapshot.entries, username, messageId)
            when (val written = index.write(rotated, snapshot.messageId)) {
                is CloudResult.Success -> return CloudResult.Success(dropped)
                is CloudResult.Failure -> {
                    if (written.message != INDEX_CHANGED_MESSAGE || attempt >= MAX_INDEX_ATTEMPTS) {
                        return written
                    }
                    // Conflict with attempts left: loop and merge onto the fresh snapshot.
                }
            }
        }
        // Unreachable: the final attempt always returns above. Kept so the loop has a total answer.
        return CloudResult.Failure(CloudFailure.SERVER, INDEX_CHANGED_MESSAGE)
    }

    /**
     * Everything the app does not model, plus the three session keys the web's own backup carries.
     * Without this a restore followed by an upload would drop the user's web settings.
     */
    private suspend fun extraKeys(session: CloudSession): Map<String, JsonElement> {
        val pending = sessions.pendingPayload()
        val stored = pending
            ?.let { raw -> runCatching { telegramJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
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
        // No top-level `cloud_password_hash` on the wire (Phase 8e): the web never writes it
        // (database.js:86 excludes it, :668 filters it from the payload), its login reads
        // `_profile.passwordHash` only (:566), and its restore copying it (:788) is redundant
        // with the value login already stored locally (:570). `_profile.passwordHash` above
        // remains the single authoritative copy both clients verify against. Removing also
        // strips any copy a legacy pending document seeded into `extra`.
        extra.remove("cloud_password_hash")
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
     * Keeps the whole document, not only its unmodelled keys: list layout flags, custom
     * posters and notification scan progress are modelled keys the app's database cannot hold, and
     * `WebPayloadSupport.carryOver` needs their original values on the next upload.
     */
    private suspend fun rememberPendingPayload(payload: String) {
        // Best-effort in both callers (restore and publish): the import/upload has already
        // succeeded by the time this runs, so a DataStore failure here must not escape as an
        // exception and turn a successful restore/publish into a reported failure. The cost of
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
        val root = runCatching { telegramJson.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return false
        val profile = root[PROFILE_KEY] as? JsonObject
        val owner = (profile?.get("username") as? JsonPrimitive)?.content
            ?: (root["cloud_username"] as? JsonPrimitive)?.content
            ?: return false
        return owner == username
    }

    private companion object {
        const val PROFILE_KEY = "_profile"

        /** The web's 0-10 scale; the app only ever stores ratings out of ten. */
        const val WEB_RATING_SCALE = 10

        /**
         * Index-write attempts per backup (the document itself is uploaded once). Three cover a
         * concurrent rotation landing mid-write; contention beyond that fails explicitly.
         */
        const val MAX_INDEX_ATTEMPTS = 3

        /** Compiled once: `upload` runs on every backup instead of rebuilding the pattern. */
        val UNSAFE_USERNAME_CHARS = Regex("[^A-Za-z0-9_-]")
    }
}
