package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import kotlinx.coroutines.flow.Flow

/**
 * The optional Google Drive account connection.
 *
 * OAuth proves the Google account and authorises `drive.file` only; the passphrase-derived
 * encryption key stays independent and local. Connecting discovers the app's private backup
 * folder (or its absence) without creating any server-side account.
 */
interface CloudAccountRepository {

    /** The connected account, or null. Emits again on every connect/sign-out/state change. */
    val session: Flow<CloudSession?>

    /**
     * Starts Google OAuth with PKCE and returns the authorization URL the UI opens in a Custom
     * Tab. Fails with [com.alfifi.tvtracker.core.domain.model.CloudFailure.INSUFFICIENT_SCOPE]
     * or OAUTH_UNAVAILABLE when the client is not configured / no browser is available.
     */
    suspend fun startGoogleAuthorization(): CloudResult<String>

    /**
     * Completes OAuth from the redirect URI: validates state, exchanges the code, loads the
     * Google account label/binding, discovers the app folders and the latest backup. The stored
     * session has [CloudSession.isConnected] true and is not yet configured with a passphrase.
     */
    suspend fun completeGoogleAuthorization(callbackUri: String): CloudResult<CloudSession>

    /** Creates the passphrase-derived key and backup id, sets the local display name, saves the
     * first encrypted backup and returns the configured session. */
    suspend fun setupPassphrase(passphrase: String, displayName: String): CloudResult<CloudSession>

    /** Opens the newest Drive backup with [passphrase], verifies the account binding, saves the
     * session and replaces local data with it. A wrong passphrase never uploads anything. */
    suspend fun restoreWithPassphrase(passphrase: String): CloudResult<CloudSession>

    /** Clears local session keys/tokens only; local data and Drive backups stay untouched. */
    suspend fun logout()

    /**
     * Deletes only app-created backup/share folders and files, attempts token revocation, then
     * clears the local session.
     */
    suspend fun deleteDriveBackups(): CloudResult<Unit>

    /** Updates the avatar used by the next cloud backup; null writes an explicit clear. */
    suspend fun updateProfileImage(imageUrl: String?)
}
