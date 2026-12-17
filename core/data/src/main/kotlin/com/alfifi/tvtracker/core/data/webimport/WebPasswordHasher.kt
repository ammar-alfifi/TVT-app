package com.alfifi.tvtracker.core.data.webimport

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Password hashing.
 *
 * Two formats are accepted, and only one is ever written:
 *
 * - **Current:** `pbkdf2-sha256$<iterations>$<salt>$<key>` — salted, iterated PBKDF2-HMAC-SHA256.
 *   The definition is pure Kotlin over `Mac`/`MessageDigest` so a hash written on one Android
 *   version verifies on every other one (the platform `SecretKeyFactory` only gained SHA-256 in
 *   API 26, and this app supports 24).
 * - **Legacy:** lower-case hex SHA-256 of the UTF-8 password, no salt, no iterations — the web's
 *   own format (`js/database.js:122-129`). It is still *read* so existing accounts keep signing in,
 *   and [needsUpgrade] makes the sign-in path replace it with the current format.
 *
 * The previous version of this file was deliberately the weakest possible implementation; this one
 * is the strongest that can still open an account created before it existed.
 */
object WebPasswordHasher {

    const val MIN_LENGTH: Int = 6

    /** Format marker of the current hash; also its first `$`-separated field. */
    const val ALGORITHM: String = "pbkdf2-sha256"

    /** OWASP 2023 floor for PBKDF2-HMAC-SHA256. */
    const val ITERATIONS: Int = 210_000

    private const val SALT_BYTES = 16
    private const val KEY_BYTES = 32

    /**
     * Ceilings for the fields of a *stored* hash.
     *
     * The stored value comes from a document other clients can write, and it drives the work
     * [verify] does: `iterations` multiplies the HMAC loop and the key length multiplies the block
     * count. Without these bounds one malformed document turns every sign-in attempt into minutes
     * of CPU. [ITERATIONS] is the only value this app ever writes, so it is also the ceiling; a
     * future bump has to raise this constant in the same commit.
     */
    private const val MAX_ITERATIONS = ITERATIONS
    private const val MAX_SALT_BYTES = 64
    private const val MAX_KEY_BYTES = 64

    /** The legacy web digest: 64 lower-case hex characters. */
    private val LEGACY = Regex("[0-9a-f]{64}")

    private val random = SecureRandom()

    /** The legacy web hash. Kept for reading an account the web created; never written now. */
    fun hash(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        digest.forEachIndexed { index, byte ->
            val value = byte.toInt() and 0xFF
            hex[index * 2] = HEX[value ushr 4]
            hex[index * 2 + 1] = HEX[value and 0x0F]
        }
        return String(hex)
    }

    /**
     * Derives a raw encryption key from a password with the same pure-Kotlin PBKDF2 implementation.
     * Used by client-side backup encryption; the product never stores the returned key in Telegram.
     */
    fun deriveKey(password: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray =
        pbkdf2(password, salt, iterations, KEY_BYTES)

    /** A new salted hash in the current format. A fresh salt is drawn on every call. */
    @OptIn(ExperimentalEncodingApi::class)
    fun derive(
        password: String,
        iterations: Int = ITERATIONS,
        salt: ByteArray = ByteArray(SALT_BYTES).also(random::nextBytes),
    ): String = listOf(
        ALGORITHM,
        iterations.toString(),
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(salt),
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode(pbkdf2(password, salt, iterations, KEY_BYTES)),
    ).joinToString(separator = "$")

    /** True for the legacy SHA-256 form, which [derive] should replace on the next sign-in. */
    fun needsUpgrade(stored: String?): Boolean = stored != null && LEGACY.matches(stored)

    /**
     * Constant-time verification of [password] against [stored], in either format.
     *
     * A malformed value is a failed sign-in, never an exception: the stored value comes from a
     * document other clients can write.
     */
    @Suppress("ReturnCount") // one early exit per malformed field; nesting would bury the check.
    fun verify(password: String, stored: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        if (LEGACY.matches(stored)) return constantTimeEquals(stored, hash(password))
        val parts = stored.split('$')
        if (parts.size != FIELDS || parts[0] != ALGORITHM) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1..MAX_ITERATIONS } ?: return false
        val salt = decodeOrNull(parts[2])?.takeIf { it.size in 1..MAX_SALT_BYTES } ?: return false
        val expected = decodeOrNull(parts[3])?.takeIf { it.size in 1..MAX_KEY_BYTES } ?: return false
        val actual = pbkdf2(password, salt, iterations, expected.size)
        return MessageDigest.isEqual(expected, actual)
    }

    /** `js/database.js:484-486`: at least six characters and at least one digit. */
    fun isValidPassword(password: String): Boolean =
        password.length >= MIN_LENGTH && password.any { it.isDigit() }

    /**
     * PBKDF2-HMAC-SHA256, pure Kotlin over [Mac] so the result is identical on every API level.
     * Exposed to tests to pin the published vectors (RFC 7914 §11).
     */
    internal fun pbkdf2(
        password: String,
        salt: ByteArray,
        iterations: Int,
        keyLength: Int,
    ): ByteArray {
        require(iterations >= 1) { "iterations must be positive" }
        require(keyLength >= 1) { "key length must be positive" }
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), HMAC))
        val macLength = mac.macLength
        val blocks = (keyLength + macLength - 1) / macLength
        val output = ByteArray(blocks * macLength)
        val u = ByteArray(macLength)
        val t = ByteArray(macLength)
        for (block in 1..blocks) {
            mac.update(salt)
            mac.update(indexBytes(block))
            mac.doFinal(u, 0)
            u.copyInto(t)
            repeat(iterations - 1) {
                mac.update(u)
                mac.doFinal(u, 0)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            t.copyInto(output, (block - 1) * macLength)
        }
        return output.copyOf(keyLength)
    }

    private fun indexBytes(block: Int): ByteArray = byteArrayOf(
        (block ushr 24).toByte(),
        (block ushr 16).toByte(),
        (block ushr 8).toByte(),
        block.toByte(),
    )

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeOrNull(value: String): ByteArray? = runCatching {
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(value)
    }.getOrNull()

    private fun constantTimeEquals(left: String, right: String): Boolean =
        MessageDigest.isEqual(left.toByteArray(Charsets.UTF_8), right.toByteArray(Charsets.UTF_8))

    private const val FIELDS = 4
    private const val HMAC = "HmacSHA256"
    private const val HEX_DIGITS = "0123456789abcdef"
    private val HEX: CharArray = HEX_DIGITS.toCharArray()
}
