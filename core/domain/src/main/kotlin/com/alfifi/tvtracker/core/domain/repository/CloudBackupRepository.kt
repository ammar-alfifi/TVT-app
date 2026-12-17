package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import kotlinx.coroutines.flow.Flow

/**
 * Uploads and restores the account's encrypted backup payload (AES-256-GCM envelope).
 *
 * Other accounts' documents never land through this surface: their lists arrive only through
 * their live share links (see `ProfileRepository.importSharedCloudList`), which decrypt only the
 * scoped public snapshot sealed for that token.
 */
interface CloudBackupRepository {

    /** When the last successful upload happened, for the settings screen. */
    val lastBackupAt: Flow<Long?>

    /** Uploads the current state and rotates the index. */
    suspend fun backupNow(): CloudResult<BackupReceipt>

    /**
     * Restores the account's newest document over the local library (last write wins, exactly
     * like the web), refusing another account's stale document. Used by sign-in and the explicit
     * restore action; a failed restore must never be followed by an upload of this device's state.
     */
    suspend fun restore(): CloudResult<RestoreReceipt>

    /**
     * Returns a public link to the account's document — the web's `?cloudProfile=…&token=…` form —
     * revealing only what [scope] allows (the full document, or everything but the lists).
     *
     * Reuses the token already stored for that scope when there is one; with [rotate] the stored
     * token for the scope is replaced so every link handed out before stops working. Uploads the
     * document first so the share shows the state as it is now. Fails when there is no session or
     * the document cannot be read, so an existing link is never replaced by one that drops the
     * user's other tokens.
     */
    suspend fun publishProfileShare(scope: ProfileShareScope, rotate: Boolean = false): CloudResult<String>

    /**
     * Invalidates every live token for [scope] by removing it from the document and uploading
     * the result. Idempotent: with no token stored there is nothing to upload.
     */
    suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit>

    /**
     * Returns a live link revealing only the owner's list named [listName] — the same
     * `?cloudProfile=…&token=…` form as a profile link, with a list-scoped token. [listId] is
     * the stable identity in the backup (a web UUID or `app-<id>`), so renaming a list or giving
     * another list the same name never aliases the granted token. Reuses the list's live token
     * unless [rotate] replaces it. Uploads first, like a profile publish.
     */
    suspend fun publishListShare(
        listName: String,
        listId: String? = null,
        rotate: Boolean = false,
    ): CloudResult<String>

    /** Invalidates every live token for the list identified by [listId] or, when absent, [listName]. */
    suspend fun revokeListShare(listName: String, listId: String? = null): CloudResult<Unit>

    /** The live profile tokens stored in the document, one entry per scope that has a link out. */
    suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>>

    /**
     * Fetches another account's document through its public share token — the web's
     * `fetchPublicData` transport: index lookup by username, document fetch, then token
     * validation against the document's own `_shareTokens`. Mirrors the web exactly, including
     * that a revoked or rotated-away token answers invalid. The returned text is already scoped
     * and stripped of credentials: only what the token grants reaches the caller.
     */
    suspend fun fetchPublicDocument(username: String, token: String): CloudResult<PublicProfileDocument>
}
