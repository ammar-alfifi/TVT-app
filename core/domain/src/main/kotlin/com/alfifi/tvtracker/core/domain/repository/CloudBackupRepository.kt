package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import kotlinx.coroutines.flow.Flow

/**
 * Uploads and restores the encrypted backup payload in Google Drive (AES-256-GCM envelope) and
 * manages the encrypted public share files kept separately from the private backup folder.
 */
interface CloudBackupRepository {

    /** When the last successful upload happened, for the settings screen. */
    val lastBackupAt: Flow<Long?>

    /** Uploads a new encrypted backup file, verifies it, trims old copies (keeping latest 3) and
     * updates live public share files best-effort. */
    suspend fun backupNow(): CloudResult<BackupReceipt>

    /**
     * Restores the account's newest Drive backup over the local library (last write wins),
     * refusing another Google account's backup or a wrong passphrase. A failed restore must
     * never be followed by an upload of this device's state.
     */
    suspend fun restore(): CloudResult<RestoreReceipt>

    /**
     * Publishes a separate encrypted public share file in `TVT Shares` with anyone/reader and
     * `allowFileDiscovery=false`; returns the link carrying the Drive file id and secret token.
     * Reuses the live token unless [rotate]; [rotate] creates a new file and invalidates the old.
     */
    suspend fun publishProfileShare(scope: ProfileShareScope, rotate: Boolean = false): CloudResult<String>

    /** Deletes/invalidates every live token for [scope] and its public share file. */
    suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit>

    /** Publishes a list-scoped share file revealing only the list named [listName]. */
    suspend fun publishListShare(
        listName: String,
        listId: String? = null,
        rotate: Boolean = false,
    ): CloudResult<String>

    /** Invalidates every live token for the list identified by [listId] or [listName]. */
    suspend fun revokeListShare(listName: String, listId: String? = null): CloudResult<Unit>

    /** The live profile tokens stored in the encrypted backup, one per scope with a link out. */
    suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>>

    /**
     * Fetches and opens a public share file by its Drive [fileId] using the link's secret
     * [token]; an expired, revoked or tampered snapshot fails closed. Needs no sign-in.
     */
    suspend fun fetchPublicDocument(fileId: String, token: String): CloudResult<PublicProfileDocument>
}
