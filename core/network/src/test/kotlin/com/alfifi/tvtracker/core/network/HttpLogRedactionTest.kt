package com.alfifi.tvtracker.core.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The debug HTTP logger prints request/response lines at BASIC level, which include the
 * full URL. Query values must never reach logcat: tokens and message ids travel there.
 * All values below are invented dummies, not real credentials.
 */
class HttpLogRedactionTest {

    @Test
    fun `every query value is redacted while names and path survive`() {
        val line = "--> GET https://example.invalid/api/items?token=dummy-secret&query=breaking HTTP/1.1"

        val redacted = redactHttpQueryValues(line)

        assertThat(redacted)
            .isEqualTo("--> GET https://example.invalid/api/items?token=REDACTED&query=REDACTED HTTP/1.1")
        assertThat(redacted).doesNotContain("dummy-secret")
        assertThat(redacted).doesNotContain("breaking")
    }

    @Test
    fun `response lines are redacted the same way`() {
        val line = "<-- 200 https://example.invalid/x?message_id=12345 (12ms)"

        assertThat(redactHttpQueryValues(line))
            .isEqualTo("<-- 200 https://example.invalid/x?message_id=REDACTED (12ms)")
    }

    @Test
    fun `lines without a query string pass through unchanged`() {
        val line = "--> GET https://example.invalid/api/version HTTP/1.1"

        assertThat(redactHttpQueryValues(line)).isEqualTo(line)
    }

    @Test
    fun `empty and already-redacted values stay stable`() {
        assertThat(redactHttpQueryValues("https://example.invalid/?a="))
            .isEqualTo("https://example.invalid/?a=REDACTED")
        assertThat(redactHttpQueryValues("https://example.invalid/?a=REDACTED"))
            .isEqualTo("https://example.invalid/?a=REDACTED")
    }
}
