package com.alfifi.tvtracker.core.sync

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.cloudSessionStore by preferencesDataStore(name = "cloud_session")

/**
 * The session, under the web's own key names.
 *
 * Keeping `telegram_sync_code` / `cloud_username` / `cloud_password_hash` / `cloud_profile_image`
 * verbatim means a user can read their own backup and recognise the values, and a future export of
 * the app's storage needs no translation table.
 */
@Singleton
class SessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStorage {

    // DataStore documents IOException as the normal outcome of a corrupt file, and a
    // wrong-typed value throws ClassCastException instead: retryWithDefault turns both into
    // one signed-out emission and a resubscription, so the scheduler's collectors survive a
    // corrupt read instead of stopping for the life of the process (auto-backup silently off).
    override val session: Flow<CloudSession?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences ->
            val username = preferences[USERNAME] ?: return@map null
            val hash = preferences[PASSWORD_HASH] ?: return@map null
            val code = preferences[SYNC_CODE]?.toLongOrNull() ?: return@map null
            // The key's presence — not its value — records that an avatar choice was made: an
            // explicit clear stores "" and must still travel as a tombstone, while a session saved
            // without an avatar must not upload a blank over a web account that has one.
            val storedImage = preferences[PROFILE_IMAGE]
            CloudSession(
                username = username,
                passwordHash = hash,
                syncCode = code,
                profileImage = storedImage,
                profileImageSet = storedImage != null,
            )
        }
        .distinctUntilChanged()

    override val lastBackupAt: Flow<Long?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences -> preferences[LAST_BACKUP_AT] }
        .distinctUntilChanged()

    override suspend fun current(): CloudSession? = session.first()

    override suspend fun save(session: CloudSession) {
        context.cloudSessionStore.edit { preferences ->
            // The upload stamp belongs to the account that produced it. Keeping it while a
            // different account signs in showed the previous account's backup date on the
            // settings screen, which reads as "this account was backed up" when it never was.
            if (preferences[USERNAME] != session.username) {
                preferences.remove(LAST_BACKUP_AT)
                // The pending document is the previous account's whole backup: carrying it
                // into the next account's uploads would merge a stranger's fields into it.
                preferences.remove(PENDING_RAW)
            }
            preferences[USERNAME] = session.username
            preferences[PASSWORD_HASH] = session.passwordHash
            preferences[SYNC_CODE] = session.syncCode.toString()
            if (session.profileImageSet) {
                preferences[PROFILE_IMAGE] = session.profileImage.orEmpty()
            } else {
                preferences.remove(PROFILE_IMAGE)
            }
        }
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        context.cloudSessionStore.edit { preferences ->
            // Guarded on a live session: a write while signed out would outlive the account —
            // [save] never clears this key on its own, so the avatar would leak into whichever
            // account signs in next.
            val signedIn = preferences[USERNAME] != null &&
                preferences[PASSWORD_HASH] != null &&
                preferences[SYNC_CODE] != null
            if (signedIn) {
                preferences[PROFILE_IMAGE] = imageUrl?.trim().orEmpty()
            }
        }
    }

    override suspend fun updateSyncCode(syncCode: Long) {
        context.cloudSessionStore.edit { preferences ->
            preferences[SYNC_CODE] = syncCode.toString()
        }
    }

    override suspend fun updateSyncCodeFor(username: String, syncCode: Long) {
        context.cloudSessionStore.edit { preferences ->
            if (preferences[USERNAME] == username) {
                preferences[SYNC_CODE] = syncCode.toString()
            }
        }
    }

    override suspend fun markBackedUp(at: Long) {
        context.cloudSessionStore.edit { preferences ->
            preferences[LAST_BACKUP_AT] = at
        }
    }

    /**
     * The document the last restore applied. The upload path carries over the fields the app cannot
     * model (web-only list flags, custom posters, notification scan progress) before replacing it.
     */
    override suspend fun savePendingPayload(documentJson: String?) {
        context.cloudSessionStore.edit { preferences ->
            if (documentJson == null) {
                preferences.remove(PENDING_RAW)
            } else {
                preferences[PENDING_RAW] = documentJson
            }
        }
    }

    override suspend fun pendingPayload(): String? = context.cloudSessionStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> preferences[PENDING_RAW] }
        .first()

    /** Clears the four session keys only — local lists, ratings and posters stay. */
    override suspend fun clear() {
        context.cloudSessionStore.edit { preferences ->
            preferences.remove(SYNC_CODE)
            preferences.remove(USERNAME)
            preferences.remove(PASSWORD_HASH)
            preferences.remove(PROFILE_IMAGE)
            preferences.remove(PENDING_RAW)
        }
    }

    private companion object {
        val SYNC_CODE = stringPreferencesKey("telegram_sync_code")
        val USERNAME = stringPreferencesKey("cloud_username")
        val PASSWORD_HASH = stringPreferencesKey("cloud_password_hash")
        val PROFILE_IMAGE = stringPreferencesKey("cloud_profile_image")
        val LAST_BACKUP_AT = longPreferencesKey("cloud_last_backup_at")
        val PENDING_RAW = stringPreferencesKey("cloud_pending_raw")
    }
}
