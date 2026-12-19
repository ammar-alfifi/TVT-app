package com.alfifi.tvtracker.core.ui.share

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The payload order and omissions of a shared rating, independent of any screen. */
class RatingShareTextTest {

    private val labels = RatingShareLabels(
        typeSeries = "Series",
        typeMovie = "Movie",
        myRating = "My rating: %1\$s of 10",
        episodeRating = "Your episode rating: %1\$s of 10",
        imdb = "IMDb %1\$s",
        episodeCode = "Season %1\$d · Episode %2\$d",
        separator = " · ",
    )

    @Test
    fun `work payload keeps identity rating imdb and review in order without external links`() {
        val text = RatingShareText.build(
            RatingShare.Work(
                title = "Dune",
                isSeries = false,
                year = "2021",
                myRating = 8.5,
                imdbRating = 8.0,
                review = "  A desert epic  ",
            ),
            labels,
        )

        assertEquals(
            listOf(
                "Dune",
                "Movie · 2021",
                "My rating: 8.5 of 10",
                "IMDb 8.0",
                "“A desert epic”",
            ).joinToString("\n"),
            text,
        )
    }

    @Test
    fun `episode payload names the show pair and score and omits missing pieces`() {
        val text = RatingShareText.build(
            RatingShare.Episode(
                showTitle = "Severance",
                season = 1,
                episode = 2,
                episodeTitle = "Half Loop",
                myRating = 9.0,
                review = null,
            ),
            labels,
        )

        assertEquals(
            listOf(
                "Severance",
                "Season 1 · Episode 2",
                "Half Loop",
                "Your episode rating: 9.0 of 10",
            ).joinToString("\n"),
            text,
        )
    }

    @Test
    fun `episode numbers stay western under an arabic device locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar"))
            val text = RatingShareText.build(
                RatingShare.Episode(showTitle = "Show", season = 2, episode = 7),
                labels,
            )
            assertEquals(
                listOf("Show", "Season 2 · Episode 7").joinToString("\n"),
                text,
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `zero or missing values never print a fake score`() {
        val text = RatingShareText.build(
            RatingShare.Work(
                title = "Title",
                isSeries = true,
                year = " ",
                myRating = 0.0,
                imdbRating = null,
                review = "   ",
            ),
            labels,
        )

        assertEquals("Title\nSeries", text)
    }
}
