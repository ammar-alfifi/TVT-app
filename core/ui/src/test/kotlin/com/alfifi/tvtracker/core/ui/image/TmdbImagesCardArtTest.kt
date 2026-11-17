package com.alfifi.tvtracker.core.ui.image

import org.junit.Assert.assertEquals
import org.junit.Test

class TmdbImagesCardArtTest {

    @Test
    fun `card still and wordmark use the w300 bucket, not w780 or original`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w300/still.jpg",
            TmdbImages.still("/still.jpg", TmdbImages.CARD_ART_SIZE),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w300/logo.png",
            TmdbImages.titleLogo("/logo.png", TmdbImages.CARD_ART_SIZE),
        )
    }

    @Test
    fun `full-screen title art keeps the original wordmark`() {
        assertEquals(
            "https://image.tmdb.org/t/p/original/logo.png",
            TmdbImages.titleLogo("/logo.png"),
        )
    }
}
