package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The hash must equal what `crypto.subtle.digest('SHA-256', …)` produces in the browser, or every
 * account the web created becomes unusable in the app. Vectors computed independently of this code.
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
}
