package com.alfifi.tvtracker.core.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.Preferences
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
 * The local session of the signed-in account.
 *
 * The password itself is never stored. The derived AES-256 key and the sync code are credentials
 * and the pending document is a whole backup, so those values are NOT stored as plaintext: each is
 * AES-GCM encrypted (see [SessionValueCipher]) before reaching DataStore. Username, salt, profile
 * image and the last-backup stamp stay plaintext — they are display/non-secret data. A legacy
 * session from before encryption used a password hash that cannot be turned into a key; it reads as
 * signed out and the user signs in again to derive the real key.
 */
@Singleton
class SessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStorage {

    private val cipher = SessionValueCipher(context)
    private val migrationLock = Mutex()

    // DataStore documents IOException as the normal outcome of a corrupt file, and a
    // wrong-typed value throws ClassCastException instead: retryWithDefault turns both into
    // one signed-out emission and a resubscription, so the scheduler's collectors survive a
    // corrupt read instead of stopping for the life of the process (auto-backup silently off).
    override val session: Flow<CloudSession?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences ->
            // Legacy plaintext (pre-encryption installs) is rewritten encrypted here, inside the
            // flow, so even a bare `session.first()` leaves the file migrated. DataStore's write
            // actor is independent of this collector, so editing from the transform cannot
            // deadlock against the emission in flight; a failed migration is swallowed (the
            // value still reads correctly) and retried on the next emission / suspend read.
            migrateLegacyValues(preferences)
            val username = preferences[USERNAME] ?: return@map null
            val key = preferences[ENCRYPTION_KEY]?.let { cipher.decrypt(it) } ?: return@map null
            val code = preferences[SYNC_CODE]?.let { cipher.decrypt(it) }?.toLongOrNull()
                ?: return@map null
            // The key's presence — not its value — records that an avatar choice was made: an
            // explicit clear stores "" and must still travel as a tombstone, while a session saved
            // without an avatar must not upload a blank over an account that has the default.
            val storedImage = preferences[PROFILE_IMAGE]
            CloudSession(
                username = username,
                encryptionKey = key,
                syncCode = code,
                keySalt = preferences[KEY_SALT].orEmpty(),
                profileImage = storedImage,
                profileImageSet = storedImage != null,
            )
        }
        .distinctUntilChanged()

    override val lastBackupAt: Flow<Long?> = context.cloudSessionStore.data
        .retryWithDefault(emptyPreferences())
        .map { preferences -> preferences[LAST_BACKUP_AT] }
        .distinctUntilChanged()

    override suspend fun current(): CloudSession? {
        val result = session.first()
        // The flow already migrated legacy values best-effort; retry here in case that attempt
        // failed, so a suspend read is the reliable migration trigger. No-op once encrypted.
        try {
            migrateLegacyValues(context.cloudSessionStore.data.first())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Corrupt/unreadable file: session.first() already reported signed-out above.
        }
        return result
    }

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
            preferences[ENCRYPTION_KEY] = cipher.encrypt(session.encryptionKey)
            preferences[KEY_SALT] = session.keySalt
            preferences[SYNC_CODE] = cipher.encrypt(session.syncCode.toString())
            preferences.remove(LEGACY_PASSWORD_HASH)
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
                preferences[ENCRYPTION_KEY] != null &&
                preferences[SYNC_CODE] != null
            if (signedIn) {
                preferences[PROFILE_IMAGE] = imageUrl?.trim().orEmpty()
            }
        }
    }

    override suspend fun updateSyncCode(syncCode: Long) {
        context.cloudSessionStore.edit { preferences ->
            preferences[SYNC_CODE] = cipher.encrypt(syncCode.toString())
        }
    }

    override suspend fun updateSyncCodeFor(username: String, syncCode: Long) {
        context.cloudSessionStore.edit { preferences ->
            if (preferences[USERNAME] == username) {
                preferences[SYNC_CODE] = cipher.encrypt(syncCode.toString())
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
        // Same legacy-upgrade duty as current(): a plaintext pending document left by an older
        // build is rewritten encrypted before it is handed back.
        migrateLegacyValues(preferences)
        return stored?.let { cipher.decrypt(it) }
    }

    /**
     * Clears the four session keys only — local lists, ratings and posters stay.
     *
     * This is the persistence step of logout (CloudAccountRepositoryImpl.logout() calls
     * [clear] via SessionStorage), so it also evicts the shared on-disk HTTP cache through
     * [HttpCacheEvictor]: responses cached while signed in must not outlive the account that
     * fetched them on this device. Eviction is best-effort — it does disk IO via OkHttp's
     * Cache.evictAll(), so it runs on Dispatchers.IO (logout is called from the main
     * dispatcher), and any failure is swallowed so logout never fails because the cache
     * hiccuped. CancellationException still propagates.
     */
    override suspend fun clear() {
        context.cloudSessionStore.edit { preferences ->
            preferences.remove(SYNC_CODE)
            preferences.remove(USERNAME)
            preferences.remove(ENCRYPTION_KEY)
            preferences.remove(KEY_SALT)
            preferences.remove(LEGACY_PASSWORD_HASH)
            preferences.remove(PROFILE_IMAGE)
            preferences.remove(PENDING_RAW)
        }
        // Best-effort only: a cache hiccup must never fail logout/sign-out.
        try {
            withContext(Dispatchers.IO) {
                HttpCacheEvictor.evictAll()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        }
    }

    /**
     * Test seam: writes a session exactly as a pre-encryption build did (plaintext protected
     * values), so tests can prove the in-place upgrade. Internal = module-only, never public API.
     */
    internal suspend fun seedLegacyPlaintextForTest(session: CloudSession, pendingPayload: String?) {
        context.cloudSessionStore.edit { preferences ->
            preferences[USERNAME] = session.username
            preferences[ENCRYPTION_KEY] = session.encryptionKey
            preferences[KEY_SALT] = session.keySalt
            preferences[SYNC_CODE] = session.syncCode.toString()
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

    /**
     * Rewrites any protected value still stored as legacy plaintext, encrypted, in one edit.
     *
     * The guard against looping is the values themselves: after a successful pass every protected
     * value carries the `enc:v1:` prefix, so the next observation finds nothing legacy to rewrite.
     * [migrationLock] only stops concurrent collectors stampeding the same edit, and each key is
     * rewritten only if it still holds the exact plaintext observed — a concurrent rotation or
     * account switch between observation and edit is never overwritten with a stale value.
     * Failures are swallowed (reads keep working on the plaintext) and retried on the next read.
     */
    private suspend fun migrateLegacyValues(snapshot: Preferences) {
        // kotlin.Pair explicitly: Preferences.Key has its own `to` operator returning
        // Preferences.Pair, which would shadow the stdlib pairing and break destructuring.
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

    private companion object {
        val SYNC_CODE = stringPreferencesKey("telegram_sync_code")
        val USERNAME = stringPreferencesKey("cloud_username")
        val ENCRYPTION_KEY = stringPreferencesKey("cloud_encryption_key")
        val KEY_SALT = stringPreferencesKey("cloud_key_salt")
        val LEGACY_PASSWORD_HASH = stringPreferencesKey("cloud_password_hash")
        val PROFILE_IMAGE = stringPreferencesKey("cloud_profile_image")
        val LAST_BACKUP_AT = longPreferencesKey("cloud_last_backup_at")
        val PENDING_RAW = stringPreferencesKey("cloud_pending_raw")

        /** The values that must never be readable as plaintext in the DataStore file. */
        val PROTECTED_KEYS = listOf(ENCRYPTION_KEY, SYNC_CODE, PENDING_RAW)
    }
}

/**
 * AES-256-GCM value encryption for the protected session values.
 *
 * Format: `enc:v1:<source>:<base64 IV>:<base64 ciphertext>` with a fresh random IV per value
 * (GCM with randomized encryption required). `<source>` tags which key encrypted the value —
 * `ks` for the AndroidKeyStore key, `file` for the software fallback key — so the two sources
 * never mix on one install: decryption uses exactly the key named by the tag, and a tagged value
 * whose key is unavailable decrypts to null (signed out) instead of falling back to the other
 * source. A value without the prefix is legacy plaintext from a pre-encryption build and is
 * returned as-is; [SessionStore] rewrites it encrypted after reading it.
 *
 * Key management: on a real device the key lives in the AndroidKeyStore (AES-256, GCM, randomized
 * encryption, never exported). The software fallback exists only because desktop JVM unit tests
 * have no AndroidKeyStore provider: if the Keystore cannot be used, a random 256-bit key is
 * generated once and kept in an app-private file under `filesDir` (sandboxed like the DataStore
 * itself). It is never derived from username/password/hash/sync code and never hardcoded.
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
    @Suppress("ReturnCount") // one early exit per malformed envelope field; nesting would bury the happy path
    fun decrypt(stored: String): String? {
        // Legacy plaintext written before encryption existed: readable as-is, upgraded by caller.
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
            // Wrong key, corrupt base64 or tampered ciphertext: unreadable, never passed through.
            null
        }
    }

    private fun encryptionKey(): Pair<SecretKey, KeySource> =
        androidKeyStoreKey()?.let { key -> key to KeySource.KEYSTORE }
            ?: (fileKey() to KeySource.FILE)

    /**
     * The AndroidKeyStore key, generated on first use. Any failure — no such provider on a desktop
     * JVM, a stubbed framework class, a Keystore error — marks the Keystore unavailable for this
     * process and returns null so the caller falls back to the software key. On a real device the
     * Keystore path is the one taken.
     */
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

    /**
     * The software fallback key: generated once with [SecureRandom] and stored raw in an
     * app-private file under `filesDir`, beside (not inside) the DataStore. Used only when the
     * AndroidKeyStore is unavailable — see the class KDoc.
     */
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
