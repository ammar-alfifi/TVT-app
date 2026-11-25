package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import kotlinx.coroutines.flow.Flow

/**
 * The web account, reproduced: a username, a SHA-256 password hash and the message id of the
 * newest backup in the shared Telegram channel.
 *
 * Everything the web's `register` / `login` / `logout` (`js/database.js:482-586`) does, including
 * the recovery path that finds an account again from the pinned index when its sync code is lost.
 */
interface CloudAccountRepository {

    /** The signed-in account, or null. Emits again on every sign-in/sign-out. */
    val session: Flow<CloudSession?>

    /** Creates the account and performs the first backup, exactly like the web's register. */
    suspend fun register(username: String, password: String): CloudResult<CloudSession>

    /** Signs in and restores, using [syncCode] when the client already has one. */
    suspend fun login(
        username: String,
        password: String,
        syncCode: Long? = null,
    ): CloudResult<CloudSession>

    /** Clears the session keys only; local lists stay. */
    suspend fun logout()

    /** Updates the avatar used by the next cloud backup; null writes an explicit clear. */
    suspend fun updateProfileImage(imageUrl: String?)

    /** Finds the account's newest backup id from the pinned index. */
    suspend fun recoverSyncCode(username: String): CloudResult<Long>

    /** True when a backup for [username] already exists — the web's `checkUsername`. */
    suspend fun isUsernameTaken(username: String): CloudResult<Boolean>
}
