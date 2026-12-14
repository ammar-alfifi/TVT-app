package com.alfifi.tvtracker.core.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class WideArtLayerTest {

    @Test
    fun `a cover wins over a custom poster`() {
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = "/backdrop.jpg",
            posterPath = "/tmdb.jpg",
            customPosterUrl = "file:///custom.jpg",
        )

        assertEquals(WideArtLayer.COVER, layer)
    }

    @Test
    fun `an episode still wins over the cover and the custom poster`() {
        val layer = wideArtLayer(
            stillPath = "/still.jpg",
            backdropPath = "/backdrop.jpg",
            posterPath = "/tmdb.jpg",
            customPosterUrl = "file:///custom.jpg",
        )

        assertEquals(WideArtLayer.STILL, layer)
    }

    @Test
    fun `a custom poster still fills a wide box that has no cover`() {
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = null,
            posterPath = null,
            customPosterUrl = "file:///custom.jpg",
        )

        assertEquals(WideArtLayer.POSTER, layer)
    }

    @Test
    fun `a custom poster wins over the TMDB poster`() {
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = null,
            posterPath = "/tmdb.jpg",
            customPosterUrl = "file:///custom.jpg",
        )

        assertEquals(WideArtLayer.POSTER, layer)
    }

    @Test
    fun `a blank cover does not hide the poster`() {
        val layer = wideArtLayer(
            stillPath = " ",
            backdropPath = "",
            posterPath = "/tmdb.jpg",
            customPosterUrl = null,
        )

        assertEquals(WideArtLayer.POSTER, layer)
    }

    @Test
    fun `a failed custom poster does not hide the TMDB poster`() {
        // WideImageWithFallback excludes each source by its own failure flag: with the
        // custom image excluded after a load error, the TMDB poster alone must still
        // select the poster tier (previously one shared flag hid both).
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = null,
            posterPath = "/tmdb.jpg",
            customPosterUrl = null,
        )

        assertEquals(WideArtLayer.POSTER, layer)
    }

    @Test
    fun `when both posters failed nothing is left but the placeholder`() {
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = null,
            posterPath = null,
            customPosterUrl = null,
        )

        assertEquals(WideArtLayer.PLACEHOLDER, layer)
    }

    @Test
    fun `nothing to draw falls back to the placeholder`() {
        val layer = wideArtLayer(
            stillPath = null,
            backdropPath = null,
            posterPath = null,
            customPosterUrl = null,
        )

        assertEquals(WideArtLayer.PLACEHOLDER, layer)
    }
}
