package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.io.encoding.Base64

/**
 * The legacy hash must equal what `crypto.subtle.digest('SHA-256', …)` produces in the browser, so
 * an account created before the salted format still signs in. The PBKDF2 implementation is pinned
 * to the published RFC 7914 §11 vectors, and the format/verify/upgrade contract is asserted here.
 */
class WebPasswordHasherTest {

    @Test
    fun `hash is lower-case hex sha-256 of the utf-8 password`() {
        assertThat(WebPasswordHasher.hash("123456"))
            .isEqualTo("8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92")
        assertThat(WebPasswordHasher.hash("Secret123"))
            .isEqualTo("2ed06766795d58a4f22d511a672f20a6b096d3fe5b56af3a744678a9a356fd82")
    }

    @Test
    fun `a non-ascii password is hashed as utf-8 bytes`() {
        // The web runs `new TextEncoder().encode(password)`, which is UTF-8; a platform-default
        // charset would produce a different digest for a password typed in Arabic.
        assertThat(WebPasswordHasher.hash("كلمة1"))
            .isNotEqualTo(WebPasswordHasher.hash("كلمه1"))
        assertThat(WebPasswordHasher.hash("كلمة1")).hasLength(64)
    }

    @Test
    fun `password rules match the web form`() {
        assertThat(WebPasswordHasher.isValidPassword("12345")).isFalse()
        assertThat(WebPasswordHasher.isValidPassword("abcdef")).isFalse()
        assertThat(WebPasswordHasher.isValidPassword("abcde1")).isTrue()
    }

    // ---- BUG-02: salted, iterated hashes ----

    @Test
    fun `pbkdf2 matches the published rfc 7914 vectors`() {
        assertThat(WebPasswordHasher.pbkdf2("passwd", "salt".toByteArray(), 1, 64).toHex())
            .isEqualTo(
                "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc" +
                    "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            )
        assertThat(WebPasswordHasher.pbkdf2("Password", "NaCl".toByteArray(), 80_000, 64).toHex())
            .isEqualTo(
                "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56" +
                    "a1d425a1225833549adb841b51c9b3176a272bdebba1d078478f62b397f33c8d",
            )
    }

    @Test
    fun `a derived hash is salted, versioned and verifiable`() {
        val first = WebPasswordHasher.derive("Secret123")
        val second = WebPasswordHasher.derive("Secret123")

        assertThat(first).matches("pbkdf2-sha256\\$\\d+\\$[A-Za-z0-9_-]+\\$[A-Za-z0-9_-]+")
        // A fresh salt per call is what makes two equal passwords hash differently.
        assertThat(first).isNotEqualTo(second)
        assertThat(WebPasswordHasher.verify("Secret123", first)).isTrue()
        assertThat(WebPasswordHasher.verify("Secret124", first)).isFalse()
        assertThat(WebPasswordHasher.needsUpgrade(first)).isFalse()
    }

    @Test
    fun `a legacy digest still verifies and is flagged for upgrade`() {
        val legacy = WebPasswordHasher.hash("Secret123")

        assertThat(WebPasswordHasher.verify("Secret123", legacy)).isTrue()
        assertThat(WebPasswordHasher.verify("Secret124", legacy)).isFalse()
        assertThat(WebPasswordHasher.needsUpgrade(legacy)).isTrue()
    }

    @Test
    fun `a tampered or malformed stored value never verifies`() {
        val derived = WebPasswordHasher.derive("Secret123")
        val parts = derived.split('$')
        val tampered = listOf(parts[0], parts[1], parts[2], "AAAAAAAA").joinToString("$")

        assertThat(WebPasswordHasher.verify("Secret123", tampered)).isFalse()
        assertThat(WebPasswordHasher.verify("Secret123", null)).isFalse()
        assertThat(WebPasswordHasher.verify("Secret123", "")).isFalse()
        assertThat(WebPasswordHasher.verify("Secret123", "pbkdf2-sha256\$abc\$salt\$key")).isFalse()
        assertThat(WebPasswordHasher.verify("Secret123", "md5\$1\$a\$b")).isFalse()
    }

    /**
     * The stored value is attacker/corruption-controlled and it drives the work `verify` does, so
     * every field that multiplies the loop is bounded. Without the caps a single document makes
     * every sign-in attempt burn minutes of CPU (and, before the dispatcher fix, on the main thread).
     */
    @Test
    fun `an out-of-policy stored value is refused before any work`() {
        val salt = Base64.UrlSafe.encode(ByteArray(16))
        val key = Base64.UrlSafe.encode(ByteArray(32))

        // 1M iterations is the value the old code accepted; the ceiling is what this app writes.
        assertThat(WebPasswordHasher.verify("Secret123", "pbkdf2-sha256\$1000000\$$salt\$$key"))
            .isFalse()
        // A key longer than any format this app writes would multiply the block count.
        val hugeKey = Base64.UrlSafe.encode(ByteArray(1024))
        assertThat(WebPasswordHasher.verify("Secret123", "pbkdf2-sha256\$210000\$$salt\$$hugeKey"))
            .isFalse()
        // Same for the salt, which is re-hashed on every iteration.
        val hugeSalt = Base64.UrlSafe.encode(ByteArray(1024))
        assertThat(WebPasswordHasher.verify("Secret123", "pbkdf2-sha256\$210000\$$hugeSalt\$$key"))
            .isFalse()
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }
}
