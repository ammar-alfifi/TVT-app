package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Client-side encryption for Google Drive backups and public share files.
 *
 * The private backup envelope (`tvt-backup-v3`) is:
 * - GZIP-compressed and AES-256-GCM sealed with a key derived from the user's independent
 *   passphrase via PBKDF2-HMAC-SHA256 with a random per-account salt; no password verifier is
 *   stored anywhere — opening the AEAD envelope proves the passphrase;
 * - bound through AES-GCM AAD to a random `backupId` stored in the header, never to a Google
 *   account name/email; the stable account-binding hash travels inside the encrypted payload.
 *
 * Public shares are separate files (`tvt-share-v3`) sealed with a key derived from the
 * high-entropy capability token in the link; the expiry and scope ride inside the encrypted
 * wrapper and an expired/revoked/tampered snapshot fails closed.
 */
@OptIn(ExperimentalEncodingApi::class)
@Suppress("TooManyFunctions") // one cohesive envelope/snapshot codec
internal object CloudBackupCrypto {

    const val FORMAT = "tvt-backup-v3"
    const val SHARE_FORMAT = "tvt-share-v3"
    const val ITERATIONS = WebPasswordHasher.ITERATIONS
    const val SALT_BYTES = 16
    const val KEY_BYTES = 32

    private const val KDF = "pbkdf2-sha256"
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val MAIN_AAD_PREFIX = "tvt-backup-v3:"
    private const val SHARE_AAD_PREFIX = "tvt-share-v3:"
    private const val SHARE_KEY_DOMAIN = "tvt-share-key-v3:"
    private const val FORMAT_KEY = "format"
    private const val NONCE_KEY = "nonce"
    private const val CIPHERTEXT_KEY = "ciphertext"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val random = SecureRandom()

    data class Envelope(
        val salt: ByteArray,
        val iterations: Int,
        val backupId: String,
        val root: JsonObject,
    ) {
        override fun equals(other: Any?): Boolean = other is Envelope &&
            salt.contentEquals(other.salt) &&
            iterations == other.iterations &&
            backupId == other.backupId &&
            root == other.root

        override fun hashCode(): Int = listOf(salt.contentHashCode(), iterations, backupId, root).hashCode()
    }

    data class ShareSnapshot(
        val text: String,
        val noLists: Boolean,
        val listName: String? = null,
        val listId: String? = null,
        val expiresAt: String,
    )

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also(random::nextBytes)

    fun newBackupId(): String = UUID.randomUUID().toString()

    fun deriveKey(password: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val safeIterations = iterations.coerceIn(1, WebPasswordHasher.ITERATIONS)
        return WebPasswordHasher.deriveKey(password, salt, safeIterations)
    }

    fun encode(bytes: ByteArray): String =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

    fun decode(value: String): ByteArray? = runCatching {
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(value)
    }.getOrNull()

    fun decodeKey(encoded: String): ByteArray? =
        decode(encoded)?.takeIf { it.size == KEY_BYTES }

    fun isEnvelope(text: String): Boolean = parse(text) != null

    @Suppress("ReturnCount")
    fun parse(text: String): Envelope? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if ((root[FORMAT_KEY] as? JsonPrimitive)?.content != FORMAT) return null
        if ((root["kdf"] as? JsonPrimitive)?.content != KDF) return null
        val iterations = (root["iterations"] as? JsonPrimitive)?.content?.toIntOrNull()
            ?.takeIf { it in 1..ITERATIONS } ?: return null
        val salt = (root["salt"] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        if (salt.size != SALT_BYTES) return null
        val backupId = (root["backupId"] as? JsonPrimitive)?.content
            ?.takeIf { it.isNotBlank() } ?: return null
        return Envelope(salt = salt, iterations = iterations, backupId = backupId, root = root)
    }

    fun seal(
        payload: String,
        key: ByteArray,
        backupId: String,
        salt: ByteArray,
        iterations: Int = ITERATIONS,
    ): String {
        val compressed = gzip(payload.toByteArray(Charsets.UTF_8))
        val main = encrypt(compressed, key, MAIN_AAD_PREFIX + backupId)
        return buildJsonObject {
            put(FORMAT_KEY, FORMAT)
            put("kdf", KDF)
            put("iterations", iterations.coerceIn(1, ITERATIONS))
            put("salt", encode(salt))
            put("backupId", backupId)
            put(NONCE_KEY, encode(main.first))
            put(CIPHERTEXT_KEY, encode(main.second))
        }.toString()
    }

    @Suppress("ReturnCount")
    fun open(envelope: Envelope, key: ByteArray): String? {
        val nonce = (envelope.root[NONCE_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val ciphertext = (envelope.root[CIPHERTEXT_KEY] as? JsonPrimitive)?.content?.let(::decode)
            ?: return null
        val plain = decrypt(nonce, ciphertext, key, MAIN_AAD_PREFIX + envelope.backupId) ?: return null
        return runCatching { gunzip(plain).toString(Charsets.UTF_8) }.getOrNull()
    }

    fun open(text: String, key: ByteArray): String? =
        parse(text)?.let { envelope -> open(envelope, key) }

    /**
     * Seals one scoped public snapshot into its own file content. The capability token is the
     * only key material; the wrapper carries the grant's expiry/scope so an expired or tampered
     * snapshot fails closed without any server-side enforcement.
     */
    fun sealShare(snapshot: ShareSnapshot, token: String): String {
        val wrapper = buildJsonObject {
            when {
                snapshot.listName != null -> {
                    put("kind", "list")
                    put("listName", snapshot.listName)
                    snapshot.listId?.let { put("listId", it) }
                }
                else -> {
                    put("kind", "profile")
                    put("noLists", snapshot.noLists)
                }
            }
            put("expiresAt", snapshot.expiresAt)
            put("text", snapshot.text)
        }.toString()
        val encrypted = encrypt(
            gzip(wrapper.toByteArray(Charsets.UTF_8)),
            shareKey(token),
            SHARE_AAD_PREFIX + token,
        )
        return buildJsonObject {
            put(FORMAT_KEY, SHARE_FORMAT)
            put(NONCE_KEY, encode(encrypted.first))
            put(CIPHERTEXT_KEY, encode(encrypted.second))
        }.toString()
    }

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun openShare(text: String, token: String, now: Instant = Instant.now()): ShareSnapshot? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if ((root[FORMAT_KEY] as? JsonPrimitive)?.content != SHARE_FORMAT) return null
        val nonce = (root[NONCE_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val ciphertext = (root[CIPHERTEXT_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val plain = decrypt(nonce, ciphertext, shareKey(token), SHARE_AAD_PREFIX + token) ?: return null
        val wrapper = runCatching {
            json.parseToJsonElement(gunzip(plain).toString(Charsets.UTF_8)).jsonObject
        }.getOrNull() ?: return null
        val expiresAtRaw = (wrapper["expiresAt"] as? JsonPrimitive)?.content ?: return null
        val expiresAt = runCatching { Instant.parse(expiresAtRaw) }.getOrNull() ?: return null
        if (!expiresAt.isAfter(now)) return null
        val kind = (wrapper["kind"] as? JsonPrimitive)?.content ?: return null
        val textValue = (wrapper["text"] as? JsonPrimitive)?.content ?: return null
        return when (kind) {
            "profile" -> ShareSnapshot(
                text = textValue,
                noLists = (wrapper["noLists"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                    ?: false,
                expiresAt = expiresAtRaw,
            )
            "list" -> ShareSnapshot(
                text = textValue,
                noLists = false,
                listName = (wrapper["listName"] as? JsonPrimitive)?.content,
                listId = (wrapper["listId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
                expiresAt = expiresAtRaw,
            )
            else -> null
        }
    }

    private fun shareKey(token: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest((SHARE_KEY_DOMAIN + token).toByteArray(Charsets.UTF_8))

    private fun encrypt(plain: ByteArray, key: ByteArray, aad: String): Pair<ByteArray, ByteArray> {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return nonce to cipher.doFinal(plain)
    }

    private fun decrypt(
        nonce: ByteArray,
        ciphertext: ByteArray,
        key: ByteArray,
        aad: String,
    ): ByteArray? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        cipher.doFinal(ciphertext)
    }.getOrNull()

    private fun gzip(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { stream -> stream.write(bytes) }
        return output.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): ByteArray {
        val input = GZIPInputStream(ByteArrayInputStream(bytes))
        return input.use { it.readBytes() }
    }
}
