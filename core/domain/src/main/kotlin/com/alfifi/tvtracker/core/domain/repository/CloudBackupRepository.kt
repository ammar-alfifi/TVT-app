package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import kotlinx.coroutines.flow.Flow

/**
 * Uploads and restores the same payload the web uses, so one account serves both clients.
 *
 * Both operations are serialised: a restore must never interleave with an upload, because a backup
 * built from a half-applied payload would overwrite the user's real one.
 */
interface CloudBackupRepository {

    /** When the last successful upload happened, for the settings screen. */
    val lastBackupAt: Flow<Long?>

    /** Uploads the current state and rotates the index. */
    suspend fun backupNow(): CloudResult<BackupReceipt>

    /** Downloads the newest backup and applies it through the web import path. */
    suspend fun restore(): CloudResult<RestoreReceipt>

    /**
     * Returns a public link to the account's document — the web's `?cloudProfile=…&token=…` form,
     * which renders ratings, liked titles and lists, not just counters.
     *
     * Reuses the profile token already stored in the document when there is one; otherwise uploads
     * the document with a fresh token added. Fails when there is no session or the document cannot
     * be read, so an existing link is never replaced by one that drops the user's other tokens.
     */
    suspend fun publishProfileShare(): CloudResult<String>
}
