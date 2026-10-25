package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The last step of the personal-library bridge: the row the import wrote must end up with the same
 * metadata the app stores when the user tracks a title themselves, or the ratings grid would show a
 * title key and the profile's taste map and watch-hours estimate would stay empty.
 */
class WebTitleEnrichmentTest {

    @Test
    fun `enrichment folds tmdb metadata into the imported row`() {
        val imported = row(
            title = "tv:1396",
            posterPath = null,
            releaseDate = null,
            genres = null,
            runtimeMinutes = null,
        )

        val enriched = imported.withDetails(
            details(
                title = "Breaking Bad",
                posterPath = "/poster.jpg",
                backdropPath = "/backdrop.jpg",
                releaseDate = "2008-01-20",
                runtime = 47,
                genres = listOf(Genre(18, "دراما"), Genre(80, "جريمة")),
                imdbRating = ImdbRating(rating = 9.5, votes = 2_692_312, source = "imdb"),
                isAdult = true,
            ),
        )

        assertThat(enriched.title).isEqualTo("Breaking Bad")
        assertThat(enriched.posterPath).isEqualTo("/poster.jpg")
        assertThat(enriched.backdropPath).isEqualTo("/backdrop.jpg")
        assertThat(enriched.releaseDate).isEqualTo("2008-01-20")
        assertThat(enriched.runtimeMinutes).isEqualTo(47)
        // The dashboard splits this back into genre ids for the taste map.
        assertThat(enriched.genres).isEqualTo("18,80")
        assertThat(enriched.imdbRating).isEqualTo(9.5)
        assertThat(enriched.ratingSource).isEqualTo("imdb")
        assertThat(enriched.isAdult).isTrue()
        // The user's own decision is untouched by enrichment.
        assertThat(enriched.userRating).isEqualTo(9.0)
        assertThat(enriched.isWatched).isTrue()
        assertThat(enriched.isLiked).isTrue()
    }

    @Test
    fun `a field tmdb does not answer keeps what the row already had`() {
        val imported = row(
            title = "tv:1396",
            posterPath = "/existing.jpg",
            releaseDate = "2008-01-20",
            genres = "18",
            runtimeMinutes = 45,
        )

        val enriched = imported.withDetails(
            details(
                title = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = null,
                runtime = null,
                genres = emptyList(),
                imdbRating = null,
                isAdult = false,
            ),
        )

        assertThat(enriched.title).isEqualTo("tv:1396")
        assertThat(enriched.posterPath).isEqualTo("/existing.jpg")
        assertThat(enriched.releaseDate).isEqualTo("2008-01-20")
        assertThat(enriched.genres).isEqualTo("18")
        assertThat(enriched.runtimeMinutes).isEqualTo(45)
    }

    private fun row(
        title: String,
        posterPath: String?,
        releaseDate: String?,
        genres: String?,
        runtimeMinutes: Int?,
    ) = UserMediaEntity(
        mediaId = 1396,
        mediaType = "tv",
        title = title,
        posterPath = posterPath,
        backdropPath = null,
        userRating = 9.0,
        review = null,
        isLiked = true,
        isInWatchlist = false,
        isWatched = true,
        watchedAt = 1_700_000_000_000L,
        releaseDate = releaseDate,
        genres = genres,
        runtimeMinutes = runtimeMinutes,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun details(
        title: String,
        posterPath: String?,
        backdropPath: String?,
        releaseDate: String?,
        runtime: Int?,
        genres: List<Genre>,
        imdbRating: ImdbRating?,
        isAdult: Boolean,
    ) = MediaDetails(
        mediaId = 1396,
        mediaType = "tv",
        title = title,
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        releaseDate = releaseDate,
        runtime = runtime,
        status = null,
        homepage = null,
        genres = genres,
        externalIds = null,
        imdbRating = imdbRating,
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
        isAdult = isAdult,
        fetchedAt = 1L,
    )
}
