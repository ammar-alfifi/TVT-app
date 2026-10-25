package com.alfifi.tvtracker.core.data.webimport

import java.security.MessageDigest

/**
 * The web's password hash, reproduced byte for byte.
 *
 * `js/database.js:122-129` digests the UTF-8 password with **SHA-256 and nothing else** — no salt,
 * no PBKDF2, no iteration count — then lower-case hex. Any “improvement” here breaks login against
 * an account the web created, so this file is deliberately the weakest possible implementation of
 * an inherited design; changing it requires a migration the web would have to ship first.
 */
object WebPasswordHasher {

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

    /** `js/database.js:484-486`: at least six characters and at least one digit. */
    fun isValidPassword(password: String): Boolean =
        password.length >= MIN_LENGTH && password.any { it.isDigit() }

    const val MIN_LENGTH: Int = 6

    private const val HEX_DIGITS = "0123456789abcdef"
    private val HEX: CharArray = HEX_DIGITS.toCharArray()
}
