package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.SharedDocumentScope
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
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Hash of the account name used as the index key; plaintext names never ride in the pinned index. */
internal object CloudAccountKey {

    private const val DOMAIN = "tvt-account-v2:"

    fun of(username: String): String = hex(
        MessageDigest.getInstance("SHA-256")
            .digest((DOMAIN + username.trim()).toByteArray(Charsets.UTF_8)),
    )

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(HEX[value ushr 4])
            append(HEX[value and 0x0F])
        }
    }

    private const val HEX = "0123456789abcdef"
}

/**
 * Client-side encryption for cloud backups and public share links.
 *
 * The Telegram group only ever receives an opaque [CloudBackupCrypto.FORMAT] envelope:
 * - the private document is GZIP-compressed and AES-256-GCM sealed with a key derived from the
 *   user's password via PBKDF2-HMAC-SHA256 (random per-account salt stored in the header);
 * - no password hash is stored anywhere in the document; AEAD authentication proves the password
 *   when [open] succeeds, and a wrong password or tampered ciphertext returns `null`;
 * - public share links keep working without the owner's password because each live share token
 *   gets its own small scoped snapshot sealed with a key derived from the high-entropy token;
 *   revoked/expired tokens simply have no entry in the next envelope.
 *
 * The envelope is bound to the account name / token through AES-GCM AAD, so moving ciphertext to
 * another account or token fails authentication.
 */
@OptIn(ExperimentalEncodingApi::class)
@Suppress("TooManyFunctions") // one cohesive envelope codec: params, seal/open, shares, gzip, base64
internal object CloudBackupCrypto {

    const val FORMAT = "tvt-backup-v2"
    const val ITERATIONS = WebPasswordHasher.ITERATIONS
    const val SALT_BYTES = 16
    const val KEY_BYTES = 32

    private const val KDF = "pbkdf2-sha256"
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val MAIN_AAD_PREFIX = "tvt-backup-v2:"
    private const val SHARE_AAD_PREFIX = "tvt-share-v2:"
    private const val SHARE_KEY_DOMAIN = "tvt-share-key-v2:"
    private const val SHARE_ID_DOMAIN = "tvt-share-id-v2:"
    private const val FORMAT_KEY = "format"
    private const val NONCE_KEY = "nonce"
    private const val CIPHERTEXT_KEY = "ciphertext"
    private const val SHARES_KEY = "shares"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val random = SecureRandom()

    data class Envelope(
        val salt: ByteArray,
        val iterations: Int,
        val root: JsonObject,
    ) {
        override fun equals(other: Any?): Boolean = other is Envelope &&
            salt.contentEquals(other.salt) &&
            iterations == other.iterations &&
            root == other.root

        override fun hashCode(): Int = listOf(salt.contentHashCode(), iterations, root).hashCode()
    }

    data class ShareSnapshot(
        val text: String,
        val noLists: Boolean,
        val listName: String? = null,
        val listId: String? = null,
    )

    /** A random 16-byte salt for a newly created or migrated account. */
    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also(random::nextBytes)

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

    /**
     * Parses an envelope header without touching the ciphertext. Returns null for a legacy
     * plaintext document (so callers can still migrate it) or for malformed JSON.
     */
    @Suppress("ReturnCount") // one early exit per malformed envelope header field
    fun parse(text: String): Envelope? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if ((root[FORMAT_KEY] as? JsonPrimitive)?.content != FORMAT) return null
        if ((root["kdf"] as? JsonPrimitive)?.content != KDF) return null
        val iterations = (root["iterations"] as? JsonPrimitive)?.content?.toIntOrNull()
            ?.takeIf { it in 1..ITERATIONS } ?: return null
        val salt = (root["salt"] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        if (salt.size != SALT_BYTES) return null
        return Envelope(salt = salt, iterations = iterations, root = root)
    }

    /**
     * Seals [payload] into an envelope. [grants] are the live public share tokens currently in the
     * payload; each gets a scoped, independently encrypted snapshot so recipient devices never need
     * the owner's password and the private document never leaves the device in the clear.
     */
    fun seal(
        payload: String,
        key: ByteArray,
        username: String,
        salt: ByteArray,
        iterations: Int = ITERATIONS,
        grants: List<CloudShareTokens.ShareGrant>,
    ): String {
        val compressed = gzip(payload.toByteArray(Charsets.UTF_8))
        val main = encrypt(compressed, key, MAIN_AAD_PREFIX + username.trim())
        val shares = sharesObject(payload, grants)
        return buildJsonObject {
            put(FORMAT_KEY, FORMAT)
            put("kdf", KDF)
            put("iterations", iterations.coerceIn(1, ITERATIONS))
            put("salt", encode(salt))
            put(NONCE_KEY, encode(main.first))
            put(CIPHERTEXT_KEY, encode(main.second))
            if (shares.isNotEmpty()) put(SHARES_KEY, shares)
        }.toString()
    }

    /** Opens an envelope with the password-derived [key]; null on wrong key, AAD mismatch or tamper. */
    @Suppress("ReturnCount") // nonce, ciphertext, decrypt, gunzip
    fun open(envelope: Envelope, key: ByteArray, username: String): String? {
        val nonce = (envelope.root[NONCE_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val ciphertext = (envelope.root[CIPHERTEXT_KEY] as? JsonPrimitive)?.content?.let(::decode)
            ?: return null
        val plain = decrypt(nonce, ciphertext, key, MAIN_AAD_PREFIX + username.trim()) ?: return null
        return runCatching { gunzip(plain).toString(Charsets.UTF_8) }.getOrNull()
    }

    fun open(text: String, key: ByteArray, username: String): String? =
        parse(text)?.let { envelope -> open(envelope, key, username) }

    /**
     * Decrypts the scoped snapshot for [token] without the owner's key. The token itself is the
     * capability; its random UUID gives the key its entropy, and the encrypted wrapper carries the
     * grant's expiry/scope so an expired or revoked link fails closed.
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod") // one guard per malformed share field
    fun openShare(text: String, token: String, now: Instant = Instant.now()): ShareSnapshot? {
        val envelope = parse(text) ?: return null
        val shares = envelope.root[SHARES_KEY] as? JsonObject ?: return null
        val entry = shares[shareId(token)] as? JsonObject ?: return null
        val nonce = (entry[NONCE_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val ciphertext = (entry[CIPHERTEXT_KEY] as? JsonPrimitive)?.content?.let(::decode) ?: return null
        val plain = decrypt(nonce, ciphertext, shareKey(token), SHARE_AAD_PREFIX + token) ?: return null
        val wrapper = runCatching {
            json.parseToJsonElement(gunzip(plain).toString(Charsets.UTF_8)).jsonObject
        }.getOrNull() ?: return null
        val expiresAt = (wrapper["expiresAt"] as? JsonPrimitive)?.content
            ?.let { raw -> runCatching { Instant.parse(raw) }.getOrNull() }
            ?: return null
        if (!expiresAt.isAfter(now)) return null
        val kind = (wrapper["kind"] as? JsonPrimitive)?.content ?: return null
        val textValue = (wrapper["text"] as? JsonPrimitive)?.content ?: return null
        return when (kind) {
            "profile" -> ShareSnapshot(
                text = textValue,
                noLists = (wrapper["noLists"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                    ?: false,
            )

            "list" -> ShareSnapshot(
                text = textValue,
                noLists = false,
                listName = (wrapper["listName"] as? JsonPrimitive)?.content,
                listId = (wrapper["listId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
            )

            else -> null
        }
    }

    private fun sharesObject(payload: String, grants: List<CloudShareTokens.ShareGrant>): JsonObject {
        if (grants.isEmpty()) return JsonObject(emptyMap())
        val entries = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
        grants.forEach { grant ->
            val scoped = scopedText(payload, grant) ?: return@forEach
            val wrapper = buildJsonObject {
                when (grant.kind) {
                    CloudShareTokens.ShareGrant.Kind.PROFILE -> {
                        put("kind", "profile")
                        put("noLists", grant.noLists)
                    }

                    CloudShareTokens.ShareGrant.Kind.LIST -> {
                        put("kind", "list")
                        grant.listName?.let { put("listName", it) }
                        grant.listId?.let { put("listId", it) }
                    }
                }
                put("expiresAt", grant.expiresAt)
                put("text", scoped)
            }.toString()
            val encrypted = encrypt(
                gzip(wrapper.toByteArray(Charsets.UTF_8)),
                shareKey(grant.token),
                SHARE_AAD_PREFIX + grant.token,
            )
            entries[shareId(grant.token)] = buildJsonObject {
                put(NONCE_KEY, encode(encrypted.first))
                put(CIPHERTEXT_KEY, encode(encrypted.second))
            }
        }
        return JsonObject(entries)
    }

    private fun scopedText(payload: String, grant: CloudShareTokens.ShareGrant): String? =
        when (grant.kind) {
            CloudShareTokens.ShareGrant.Kind.PROFILE ->
                SharedDocumentScope.profile(payload, noLists = grant.noLists)

            CloudShareTokens.ShareGrant.Kind.LIST ->
                grant.listName?.let { name -> SharedDocumentScope.onlyList(payload, name, grant.listId) }
        }

    private fun shareKey(token: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest((SHARE_KEY_DOMAIN + token).toByteArray(Charsets.UTF_8))

    /** The envelope stores only a token hash as the map key; the raw token stays in the link. */
    private fun shareId(token: String): String = hex(
        MessageDigest.getInstance("SHA-256")
            .digest((SHARE_ID_DOMAIN + token).toByteArray(Charsets.UTF_8)),
    )

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(HEX[value ushr 4])
            append(HEX[value and 0x0F])
        }
    }

    private const val HEX = "0123456789abcdef"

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
