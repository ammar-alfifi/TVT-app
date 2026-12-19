package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DetailsRatingSharesTest {

    private val details = MediaDetails(
        mediaId = 7,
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
        imdbRating = null,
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

    private val episode = EpisodeItem(
        episodeId = 1,
        seasonNumber = 1,
        episodeNumber = 2,
        name = "Ep",
        overview = null,
        stillPath = null,
        airDate = null,
        runtime = null,
    )

    @Test
    fun `episode rating share uses state score review and episode title`() {
        val state = DetailsUiState(
            episodeStates = mapOf(
                1 to mapOf(
                    2 to EpisodeWatchState(1, 2, true, 8.5, review = "Nice"),
                ),
            ),
        )

        assertThat(DetailsRatingShares.episode(details, state, episode)).isEqualTo(
            RatingShare.Episode(
                showTitle = "Show",
                season = 1,
                episode = 2,
                episodeTitle = "Ep",
                myRating = 8.5,
                review = "Nice",
            ),
        )
    }

    @Test
    fun `an unrated episode without a review shares nothing`() {
        assertThat(DetailsRatingShares.episode(details, DetailsUiState(), 1, 2, "Ep")).isNull()
    }
}
