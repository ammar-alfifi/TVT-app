package com.alfifi.tvtracker.feature.library.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StoredImageHttpsUrlTest {

    @Test
    fun `https urls are accepted for remote poster download`() {
        assertThat(isHttpsUrl("https://image.tmdb.org/t/p/w500/poster.jpg")).isTrue()
        assertThat(isHttpsUrl("  https://image.tmdb.org/t/p/w500/poster.jpg  ")).isTrue()
    }

    @Test
    fun `http urls are rejected for remote poster download`() {
        assertThat(isHttpsUrl("http://image.tmdb.org/t/p/w500/poster.jpg")).isFalse()
    }

    @Test
    fun `non-https schemes are rejected for remote poster download`() {
        assertThat(isHttpsUrl("file:///data/data/com.alfifi.tvtracker/poster.jpg")).isFalse()
        assertThat(isHttpsUrl("content://media/external/images/media/1")).isFalse()
        assertThat(isHttpsUrl("")).isFalse()
        assertThat(isHttpsUrl("httpsx://image.tmdb.org/poster.jpg")).isFalse()
    }
}
