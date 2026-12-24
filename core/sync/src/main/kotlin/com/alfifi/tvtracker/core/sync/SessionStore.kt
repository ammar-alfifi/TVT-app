package com.alfifi.tvtracker.core.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.network.HttpCacheEvictor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private val Context.cloudSessionStore by preferencesDataStore(name = "cloud_session")

/**
 * The local session of the connected Google Drive account.
 *
 * The passphrase is never stored. The derived AES-256 key, the OAuth refresh token and the
 * pending restored backup are credentials/whole backups and are encrypted with an
 * AndroidKeyStore key ([SessionValueCipher]) before reaching DataStore. An old remote-account
 * session has no Google binding/refresh token and therefore reads as signed out; local Room data
 * is untouched.
 */
@Singleton
@Suppress("TooManyFunctions")
class SessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStorage {

    private val cipher = SessionValueCipher(context)
    private val migrationLock = Mutex()

    override val session: Flow<CloudSession?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences ->
            migrateLegacyValues(preferences)
            preferences.toSession()
        }
        .distinctUntilChanged()

    @Suppress("ReturnCount")
    private fun Preferences.toSession(): CloudSession? {
        val binding = this[BINDING] ?: return null
        val refresh = this[REFRESH_TOKEN]?.let { cipher.decrypt(it) } ?: return null
        val key = this[ENCRYPTION_KEY]?.let { cipher.decrypt(it) }.orEmpty()
        val storedImage = this[PROFILE_IMAGE]
        return CloudSession(
            accountLabel = this[ACCOUNT_LABEL].orEmpty(),
            accountBinding = binding,
            displayName = this[DISPLAY_NAME].orEmpty(),
            encryptionKey = key,
            keySalt = this[KEY_SALT].orEmpty(),
            iterations = this[ITERATIONS]?.toIntOrNull() ?: 0,
            backupId = this[BACKUP_ID].orEmpty(),
            refreshToken = refresh,
            backupsFolderId = this[BACKUPS_FOLDER_ID].orEmpty(),
            sharesFolderId = this[SHARES_FOLDER_ID].orEmpty(),
            latestFileId = this[LATEST_FILE_ID]?.takeIf { it.isNotBlank() },
            profileImage = storedImage,
            profileImageSet = storedImage != null,
            needsReconnect = this[NEEDS_RECONNECT] ?: false,
        )
    }

    override val lastBackupAt: Flow<Long?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences -> preferences[LAST_BACKUP_AT] }
        .distinctUntilChanged()

    override suspend fun current(): CloudSession? {
        val result = session.first()
        try {
            migrateLegacyValues(context.cloudSessionStore.data.first())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        }
        return result
    }

    override suspend fun save(session: CloudSession) {
        context.cloudSessionStore.edit { preferences ->
            // The upload stamp and pending document belong to the account that produced them.
            if (preferences[BINDING] != session.accountBinding) {
                preferences.remove(LAST_BACKUP_AT)
                preferences.remove(PENDING_RAW)
            }
            preferences[ACCOUNT_LABEL] = session.accountLabel
            preferences[BINDING] = session.accountBinding
            preferences[DISPLAY_NAME] = session.displayName
            preferences[ENCRYPTION_KEY] = cipher.encrypt(session.encryptionKey)
            preferences[KEY_SALT] = session.keySalt
            preferences[ITERATIONS] = session.iterations.toString()
            preferences[BACKUP_ID] = session.backupId
            preferences[REFRESH_TOKEN] = cipher.encrypt(session.refreshToken)
            preferences[BACKUPS_FOLDER_ID] = session.backupsFolderId
            preferences[SHARES_FOLDER_ID] = session.sharesFolderId
            val latestFileId = session.latestFileId
            if (latestFileId == null) {
                preferences.remove(LATEST_FILE_ID)
            } else {
                preferences[LATEST_FILE_ID] = latestFileId
            }
            preferences[NEEDS_RECONNECT] = session.needsReconnect
            if (session.profileImageSet) {
                preferences[PROFILE_IMAGE] = session.profileImage.orEmpty()
            } else {
                preferences.remove(PROFILE_IMAGE)
            }
            clearLegacySessionKeys(preferences)
        }
    }

    override suspend fun updateProfileImage(imageUrl: String?) {
        context.cloudSessionStore.edit { preferences ->
            val signedIn = preferences[BINDING] != null && preferences[REFRESH_TOKEN] != null
            if (signedIn) {
                preferences[PROFILE_IMAGE] = imageUrl?.trim().orEmpty()
            }
        }
    }

    override suspend fun updateDriveState(
        backupsFolderId: String,
        sharesFolderId: String,
        latestFileId: String?,
        refreshToken: String?,
    ) {
        context.cloudSessionStore.edit { preferences ->
            val signedIn = preferences[BINDING] != null
            if (!signedIn) return@edit
            preferences[BACKUPS_FOLDER_ID] = backupsFolderId
            preferences[SHARES_FOLDER_ID] = sharesFolderId
            if (latestFileId == null) {
                preferences.remove(LATEST_FILE_ID)
            } else {
                preferences[LATEST_FILE_ID] = latestFileId
            }
            if (!refreshToken.isNullOrBlank()) {
                preferences[REFRESH_TOKEN] = cipher.encrypt(refreshToken)
            }
        }
    }

    override suspend fun markLegacySessionLoggedOut() {
        context.cloudSessionStore.edit { preferences -> clearLegacySessionKeys(preferences) }
    }

    override suspend fun markBackedUp(at: Long) {
        context.cloudSessionStore.edit { preferences ->
            preferences[LAST_BACKUP_AT] = at
        }
    }

    override suspend fun savePendingPayload(documentJson: String?) {
        context.cloudSessionStore.edit { preferences ->
            if (documentJson == null) {
                preferences.remove(PENDING_RAW)
            } else {
                preferences[PENDING_RAW] = cipher.encrypt(documentJson)
            }
        }
    }

    override suspend fun pendingPayload(): String? {
        val preferences = context.cloudSessionStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .first()
        val stored = preferences[PENDING_RAW]
        migrateLegacyValues(preferences)
        return stored?.let { cipher.decrypt(it) }
    }

    /**
     * Clears every session key only — local lists, ratings and posters stay. Also evicts the
     * shared HTTP cache best-effort so cached responses do not outlive the account.
     */
    override suspend fun clear() {
        context.cloudSessionStore.edit { preferences ->
            preferences.remove(ACCOUNT_LABEL)
            preferences.remove(BINDING)
            preferences.remove(DISPLAY_NAME)
            preferences.remove(ENCRYPTION_KEY)
            preferences.remove(KEY_SALT)
            preferences.remove(ITERATIONS)
            preferences.remove(BACKUP_ID)
            preferences.remove(REFRESH_TOKEN)
            preferences.remove(BACKUPS_FOLDER_ID)
            preferences.remove(SHARES_FOLDER_ID)
            preferences.remove(LATEST_FILE_ID)
            preferences.remove(NEEDS_RECONNECT)
            preferences.remove(PROFILE_IMAGE)
            preferences.remove(PENDING_RAW)
            clearLegacySessionKeys(preferences)
        }
        try {
            withContext(Dispatchers.IO) {
                HttpCacheEvictor.evictAll()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        }
    }

    /** Test seam: writes a session's protected values as legacy plaintext (pre-encryption). */
    internal suspend fun seedLegacyPlaintextForTest(session: CloudSession, pendingPayload: String?) {
        context.cloudSessionStore.edit { preferences ->
            preferences[ACCOUNT_LABEL] = session.accountLabel
            preferences[BINDING] = session.accountBinding
            preferences[DISPLAY_NAME] = session.displayName
            preferences[ENCRYPTION_KEY] = session.encryptionKey
            preferences[KEY_SALT] = session.keySalt
            preferences[ITERATIONS] = session.iterations.toString()
            preferences[BACKUP_ID] = session.backupId
            preferences[REFRESH_TOKEN] = session.refreshToken
            preferences[BACKUPS_FOLDER_ID] = session.backupsFolderId
            preferences[SHARES_FOLDER_ID] = session.sharesFolderId
            val latestFileId = session.latestFileId
            if (latestFileId == null) {
                preferences.remove(LATEST_FILE_ID)
            } else {
                preferences[LATEST_FILE_ID] = latestFileId
            }
            preferences[NEEDS_RECONNECT] = session.needsReconnect
            if (session.profileImageSet) {
                preferences[PROFILE_IMAGE] = session.profileImage.orEmpty()
            } else {
                preferences.remove(PROFILE_IMAGE)
            }
            if (pendingPayload == null) {
                preferences.remove(PENDING_RAW)
            } else {
                preferences[PENDING_RAW] = pendingPayload
            }
        }
    }

    /** Test seam: writes legacy account keys this build must ignore. */
    internal suspend fun seedLegacySessionForTest() {
        context.cloudSessionStore.edit { preferences ->
            preferences[LEGACY_USERNAME] = "ammar"
            preferences[LEGACY_ENCRYPTION_KEY] = "hash"
            preferences[LEGACY_KEY_SALT] = "salt"
        }
    }

    private suspend fun migrateLegacyValues(snapshot: Preferences) {
        val legacy = PROTECTED_KEYS.mapNotNull { key ->
            snapshot[key]
                ?.takeUnless { cipher.isEncrypted(it) }
                ?.let { plain -> kotlin.Pair(key, plain) }
        }
        if (legacy.isEmpty() || !migrationLock.tryLock()) return
        try {
            context.cloudSessionStore.edit { preferences ->
                legacy.forEach { entry ->
                    if (preferences[entry.first] == entry.second) {
                        preferences[entry.first] = cipher.encrypt(entry.second)
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Best-effort upgrade only: never let a migration failure break a session read.
        } finally {
            migrationLock.unlock()
        }
    }

    private fun clearLegacySessionKeys(preferences: androidx.datastore.preferences.core.MutablePreferences) {
        preferences.remove(LEGACY_USERNAME)
        preferences.remove(LEGACY_ENCRYPTION_KEY)
        preferences.remove(LEGACY_KEY_SALT)
        preferences.remove(LEGACY_PASSWORD_HASH)
    }

    private companion object {
        val ACCOUNT_LABEL = stringPreferencesKey("google_account_label")
        val BINDING = stringPreferencesKey("google_account_binding")
        val DISPLAY_NAME = stringPreferencesKey("profile_display_name")
        val ENCRYPTION_KEY = stringPreferencesKey("cloud_encryption_key")
        val KEY_SALT = stringPreferencesKey("cloud_key_salt")
        val ITERATIONS = stringPreferencesKey("cloud_key_iterations")
        val BACKUP_ID = stringPreferencesKey("cloud_backup_id")
        val REFRESH_TOKEN = stringPreferencesKey("google_refresh_token")
        val BACKUPS_FOLDER_ID = stringPreferencesKey("google_backups_folder_id")
        val SHARES_FOLDER_ID = stringPreferencesKey("google_shares_folder_id")
        val LATEST_FILE_ID = stringPreferencesKey("google_latest_file_id")
        val NEEDS_RECONNECT = booleanPreferencesKey("google_needs_reconnect")
        val PROFILE_IMAGE = stringPreferencesKey("cloud_profile_image")
        val LAST_BACKUP_AT = longPreferencesKey("cloud_last_backup_at")
        val PENDING_RAW = stringPreferencesKey("cloud_pending_raw")

        val LEGACY_USERNAME = stringPreferencesKey("cloud_username")
        val LEGACY_ENCRYPTION_KEY = stringPreferencesKey("cloud_encryption_key_legacy")
        val LEGACY_KEY_SALT = stringPreferencesKey("cloud_key_salt_legacy")
        val LEGACY_PASSWORD_HASH = stringPreferencesKey("cloud_password_hash")

        val PROTECTED_KEYS = listOf(ENCRYPTION_KEY, REFRESH_TOKEN, PENDING_RAW)
    }
}

/**
 * AES-256-GCM value encryption for the protected session values.
 *
 * Format: `enc:v1:<source>:<base64 IV>:<base64 ciphertext>`. `<source>` tags which key encrypted
 * the value — `ks` for the AndroidKeyStore key, `file` for the software fallback used only in
 * JVM unit tests. A value without the prefix is legacy plaintext from a pre-encryption build and
 * is returned as-is; [SessionStore] rewrites it encrypted after reading it.
 */
private class SessionValueCipher(private val context: Context) {

    private enum class KeySource(val tag: String) {
        KEYSTORE("ks"),
        FILE("file"),
    }

    @Volatile
    private var cachedKeystoreKey: SecretKey? = null

    @Volatile
    private var keystoreUnavailable: Boolean = false

    @Volatile
    private var cachedFileKey: SecretKey? = null

    fun isEncrypted(stored: String): Boolean = stored.startsWith(PREFIX)

    @OptIn(ExperimentalEncodingApi::class)
    fun encrypt(plain: String): String {
        val (key, source) = encryptionKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return listOf("enc", "v1", source.tag, Base64.Default.encode(cipher.iv), Base64.Default.encode(ciphertext))
            .joinToString(separator = ":")
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Suppress("ReturnCount")
    fun decrypt(stored: String): String? {
        if (!isEncrypted(stored)) return stored
        val parts = stored.split(":")
        if (parts.size != PART_COUNT || parts[0] != "enc" || parts[1] != "v1") return null
        val key = when (parts[2]) {
            KeySource.KEYSTORE.tag -> androidKeyStoreKey()
            KeySource.FILE.tag -> fileKey()
            else -> null
        } ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(TAG_BITS, Base64.Default.decode(parts[3])),
            )
            cipher.doFinal(Base64.Default.decode(parts[4])).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun encryptionKey(): Pair<SecretKey, KeySource> =
        androidKeyStoreKey()?.let { key -> key to KeySource.KEYSTORE }
            ?: (fileKey() to KeySource.FILE)

    private fun androidKeyStoreKey(): SecretKey? = cachedKeystoreKey ?: if (keystoreUnavailable) {
        null
    } else {
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            val existing = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
            val key = existing?.secretKey ?: generateKeystoreKey()
            cachedKeystoreKey = key
            key
        } catch (_: Exception) {
            keystoreUnavailable = true
            null
        }
    }

    private fun generateKeystoreKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    @Synchronized
    private fun fileKey(): SecretKey {
        cachedFileKey?.let { return it }
        val keyFile = File(context.filesDir, FALLBACK_KEY_FILE)
        val stored = if (keyFile.isFile) {
            try {
                keyFile.readBytes()
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val bytes = if (stored != null && stored.size == KEY_BYTES) {
            stored
        } else {
            ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }.also { fresh ->
                keyFile.parentFile?.mkdirs()
                val tempFile = File(keyFile.parentFile, "$FALLBACK_KEY_FILE.tmp")
                tempFile.writeBytes(fresh)
                if (!tempFile.renameTo(keyFile)) {
                    keyFile.writeBytes(fresh)
                    tempFile.delete()
                }
            }
        }
        return SecretKeySpec(bytes, "AES").also { cachedFileKey = it }
    }

    private companion object {
        const val PREFIX: String = "enc:v1:"
        const val PART_COUNT: Int = 5
        const val TRANSFORMATION: String = "AES/GCM/NoPadding"
        const val TAG_BITS: Int = 128
        const val KEY_BITS: Int = 256
        const val KEY_BYTES: Int = 32
        const val KEYSTORE_ALIAS: String = "tvtracker_session_v1"
        const val FALLBACK_KEY_FILE: String = "session_key_v1.key"
    }
}
