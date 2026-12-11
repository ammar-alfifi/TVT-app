package com.alfifi.tvtracker.feature.details.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaViewerHttpsUrlTest {

    @Test
    fun `https urls are accepted for gallery download`() {
        assertThat(isHttpsUrl("https://image.tmdb.org/t/p/original/poster.jpg")).isTrue()
        assertThat(isHttpsUrl("  https://image.tmdb.org/t/p/original/poster.jpg  ")).isTrue()
    }

    @Test
    fun `http urls are rejected for gallery download`() {
        assertThat(isHttpsUrl("http://image.tmdb.org/t/p/original/poster.jpg")).isFalse()
    }

    @Test
    fun `non-https schemes are rejected for gallery download`() {
        assertThat(isHttpsUrl("file:///data/data/com.alfifi.tvtracker/poster.jpg")).isFalse()
        assertThat(isHttpsUrl("content://media/external/images/media/1")).isFalse()
        assertThat(isHttpsUrl("")).isFalse()
        assertThat(isHttpsUrl("httpsx://image.tmdb.org/poster.jpg")).isFalse()
    }
}
