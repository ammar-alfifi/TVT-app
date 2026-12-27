package com.alfifi.tvtracker.feature.details.ui

import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The share card's source, score and cell-data guards, independent of any composable. */
class ShareCardModelTest {

    private val imdb = ImdbRating(rating = 8.4, votes = 1_500_000, source = "imdb")

    @Test
    fun `my ratings requested while available wins over public`() {
        assertThat(
            ShareCardModel.resolveSource(
                requested = ShareRatingsSource.MINE,
                publicAvailable = true,
                mineAvailable = true,
            ),
        ).isEqualTo(ShareRatingsSource.MINE)
    }

    @Test
    fun `a source with no ratings falls back to whichever can draw`() {
        assertThat(
            ShareCardModel.resolveSource(
                requested = ShareRatingsSource.MINE,
                publicAvailable = true,
                mineAvailable = false,
            ),
        ).isEqualTo(ShareRatingsSource.PUBLIC)
        assertThat(
            ShareCardModel.resolveSource(
                requested = ShareRatingsSource.PUBLIC,
                publicAvailable = false,
                mineAvailable = true,
            ),
        ).isEqualTo(ShareRatingsSource.MINE)
        assertThat(
            ShareCardModel.resolveSource(
                requested = ShareRatingsSource.MINE,
                publicAvailable = false,
                mineAvailable = false,
            ),
        ).isEqualTo(ShareRatingsSource.PUBLIC)
    }

    @Test
    fun `my ratings map keeps only positive finite personal scores`() {
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = 7.5),
                2 to EpisodeWatchState(1, 2, isWatched = true, userRating = 0.0),
                3 to EpisodeWatchState(1, 3, isWatched = true, userRating = Double.NaN),
                4 to EpisodeWatchState(1, 4, isWatched = true, userRating = null),
                5 to EpisodeWatchState(1, 5, isWatched = false, userRating = 9.0),
            ),
            2 to mapOf(
                1 to EpisodeWatchState(2, 1, isWatched = true, userRating = -3.0),
            ),
        )

        val ratings = ShareCardModel.ratings(
            source = ShareRatingsSource.MINE,
            publicRatings = mapOf(1 to mapOf(1 to RatingValue(8.8, source = RatingSource.IMDB))),
            states = states,
        )

        assertThat(ratings).containsExactly(1, mapOf(1 to 7.5, 5 to 9.0))
    }

    @Test
    fun `public ratings map keeps only positive finite community scores`() {
        val publicRatings = mapOf(
            1 to mapOf(
                1 to RatingValue(8.8, source = RatingSource.IMDB),
                2 to RatingValue(0.0, source = RatingSource.IMDB),
                3 to RatingValue(Double.NaN, source = RatingSource.IMDB),
            ),
            2 to mapOf(1 to RatingValue(-1.0, source = RatingSource.IMDB)),
        )

        val ratings = ShareCardModel.ratings(
            source = ShareRatingsSource.PUBLIC,
            publicRatings = publicRatings,
            states = mapOf(1 to mapOf(1 to EpisodeWatchState(1, 1, isWatched = true, userRating = 9.5))),
        )

        assertThat(ratings).containsExactly(1, mapOf(1 to 8.8))
    }

    @Test
    fun `public header prints imdb score and its votes`() {
        val score = ShareCardModel.headerScore(
            details = details(imdb = imdb),
            titleRating = 9.5,
            episodePoints = listOf(point(1, average = 7.0, count = 2)),
            source = ShareRatingsSource.PUBLIC,
        )

        assertThat(score).isEqualTo(ShareCardScore(value = 8.4, votes = 1_500_000))
    }

    @Test
    fun `my header prints my title rating and never imdb's votes`() {
        val score = ShareCardModel.headerScore(
            details = details(imdb = imdb),
            titleRating = 9.5,
            episodePoints = listOf(point(1, average = 7.0, count = 2)),
            source = ShareRatingsSource.MINE,
        )

        assertThat(score).isEqualTo(ShareCardScore(value = 9.5))
    }

    @Test
    fun `my header falls back to my weighted episode average when the title is unrated`() {
        val score = ShareCardModel.headerScore(
            details = details(imdb = imdb),
            titleRating = null,
            episodePoints = listOf(
                point(1, average = 8.0, count = 1),
                point(2, average = 6.0, count = 3),
                point(3, average = Double.NaN, count = 2),
            ),
            source = ShareRatingsSource.MINE,
        )

        // (8.0×1 + 6.0×3) / 4 = 6.5; the invalid point is ignored.
        assertThat(score).isEqualTo(ShareCardScore(value = 6.5))
    }

    @Test
    fun `my header without any of my scores is absent instead of showing imdb`() {
        val score = ShareCardModel.headerScore(
            details = details(imdb = imdb),
            titleRating = 0.0,
            episodePoints = emptyList(),
            source = ShareRatingsSource.MINE,
        )

        assertThat(score).isNull()
    }

    @Test
    fun `my header does not require an imdb score`() {
        val score = ShareCardModel.headerScore(
            details = details(imdb = null),
            titleRating = 8.0,
            episodePoints = emptyList(),
            source = ShareRatingsSource.MINE,
        )

        assertThat(score).isEqualTo(ShareCardScore(value = 8.0))
    }

    @Test
    fun `public header is absent when the imdb score is missing or zero`() {
        for (rating in listOf(null, ImdbRating(0.0, 10, "imdb"), ImdbRating(Double.NaN, null, "imdb"))) {
            val score = ShareCardModel.headerScore(
                details = details(imdb = rating),
                titleRating = 9.0,
                episodePoints = listOf(point(1, average = 8.0, count = 2)),
                source = ShareRatingsSource.PUBLIC,
            )
            assertThat(score).isNull()
        }
    }

    @Test
    fun `background poster prefers the first textless alternative`() {
        val withLogo = ImageChoice(url = "with-logo.jpg", isTextless = false)
        val textlessFirst = ImageChoice(url = "textless-1.jpg", isTextless = true)
        val textlessSecond = ImageChoice(url = "textless-2.jpg", isTextless = true)

        assertThat(ShareCardModel.textlessPoster(listOf(withLogo, textlessFirst, textlessSecond)))
            .isEqualTo(textlessFirst)
        assertThat(ShareCardModel.textlessPoster(listOf(withLogo))).isNull()
        assertThat(ShareCardModel.textlessPoster(emptyList())).isNull()
    }

    private fun point(season: Int, average: Double, count: Int) =
        SeasonRatingPoint(seasonNumber = season, average = average, episodeCount = count)

    private fun details(imdb: ImdbRating?) = MediaDetails(
        mediaId = 1399,
        mediaType = "tv",
        title = "Show",
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = null,
        backdropPath = null,
        releaseDate = null,
        runtime = null,
        status = null,
        homepage = null,
        genres = emptyList(),
        externalIds = null,
        imdbRating = imdb,
        numberOfSeasons = null,
        numberOfEpisodes = null,
        seasons = emptyList(),
        cast = emptyList(),
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 0L,
    )
}
