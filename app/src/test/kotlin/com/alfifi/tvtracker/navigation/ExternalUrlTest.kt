package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExternalUrlTest {

    @Test
    fun `accepts http and https links with a host`() {
        assertThat(isOpenableExternalUrl("https://www.themoviedb.org/movie/278")).isTrue()
        assertThat(isOpenableExternalUrl("http://example.com/path?query=1#fragment")).isTrue()
        assertThat(isOpenableExternalUrl("https://example.com")).isTrue()
        assertThat(isOpenableExternalUrl("https://example.com?query=1")).isTrue()
        assertThat(isOpenableExternalUrl("https://example.com#fragment")).isTrue()
        assertThat(isOpenableExternalUrl("https://user@example.com:8080/path")).isTrue()
    }

    @Test
    fun `scheme matching ignores case and surrounding whitespace`() {
        assertThat(isOpenableExternalUrl("HTTPS://EXAMPLE.COM/Path")).isTrue()
        assertThat(isOpenableExternalUrl("Http://example.com")).isTrue()
        assertThat(isOpenableExternalUrl("  https://example.com/path  ")).isTrue()
    }

    @Test
    fun `rejects non-http schemes`() {
        assertThat(isOpenableExternalUrl("javascript:alert(1)")).isFalse()
        assertThat(isOpenableExternalUrl("intent://example.com#Intent;scheme=https;end")).isFalse()
        assertThat(isOpenableExternalUrl("file:///etc/passwd")).isFalse()
        assertThat(isOpenableExternalUrl("content://media/external/images/1")).isFalse()
        assertThat(isOpenableExternalUrl("data:text/html,<h1>hi</h1>")).isFalse()
        assertThat(isOpenableExternalUrl("ftp://example.com/file")).isFalse()
        assertThat(isOpenableExternalUrl("httpsx://example.com")).isFalse()
    }

    @Test
    fun `rejects http links without the slashes or a host`() {
        assertThat(isOpenableExternalUrl("https:example.com")).isFalse()
        assertThat(isOpenableExternalUrl("https:/example.com")).isFalse()
        assertThat(isOpenableExternalUrl("http:example.com")).isFalse()
        assertThat(isOpenableExternalUrl("https://")).isFalse()
        assertThat(isOpenableExternalUrl("https://?query=1")).isFalse()
        assertThat(isOpenableExternalUrl("https://#fragment")).isFalse()
        assertThat(isOpenableExternalUrl("https:///path")).isFalse()
    }

    @Test
    fun `rejects blank and relative strings`() {
        assertThat(isOpenableExternalUrl("")).isFalse()
        assertThat(isOpenableExternalUrl("   ")).isFalse()
        assertThat(isOpenableExternalUrl("//example.com/path")).isFalse()
        assertThat(isOpenableExternalUrl("/details?id=1")).isFalse()
        assertThat(isOpenableExternalUrl("details?id=1")).isFalse()
        assertThat(isOpenableExternalUrl("example.com/path")).isFalse()
        assertThat(isOpenableExternalUrl("://example.com")).isFalse()
    }
}
