package com.alfifi.tvtracker.core.ui.component

import com.alfifi.tvtracker.core.domain.model.customPosterKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomPosterResolutionTest {

    @Test
    fun `a custom poster wins over the TMDB path`() {
        val key = customPosterKey("movie", 42)
        val url = resolvePosterUrl(
            mediaType = "movie",
            mediaId = 42,
            posterPath = "/tmdb.jpg",
            overrides = mapOf(key to "file:///custom.jpg"),
        )

        assertEquals("file:///custom.jpg", url)
    }

    @Test
    fun `without an override the TMDB poster is used`() {
        val url = resolvePosterUrl(
            mediaType = "tv",
            mediaId = 7,
            posterPath = "/tmdb.jpg",
            overrides = emptyMap(),
        )

        assertEquals("https://image.tmdb.org/t/p/w342/tmdb.jpg", url)
    }

    @Test
    fun `a missing media key never picks up another title's override`() {
        val key = customPosterKey("movie", 42)
        val url = resolvePosterUrl(
            mediaType = null,
            mediaId = null,
            posterPath = null,
            overrides = mapOf(key to "file:///custom.jpg"),
        )

        assertNull(url)
    }
}
