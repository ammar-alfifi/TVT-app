package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreDto
import com.alfifi.tvtracker.core.network.model.TmdbImageDto
import com.alfifi.tvtracker.core.network.model.TmdbImagesDto
import com.alfifi.tvtracker.core.network.model.TmdbProviderDto
import com.alfifi.tvtracker.core.network.model.TmdbRegionProvidersDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbVideoDto
import com.alfifi.tvtracker.core.network.model.TmdbVideosDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DetailsMappersTest {

    @Test
    fun `aggregates the rating, provider categories and watchmode links`() {
        val payload = CachedDetailsPayload(
            details = TmdbDetailsResponse(
                id = 278,
                title = "The Shawshank Redemption",
                runtime = 142,
                genres = listOf(TmdbGenreDto(id = 18, name = "دراما")),
                externalIds = TmdbExternalIdsDto(imdbId = "tt0111161"),
            ),
            imdbRating = ImdbRatingResponse(rating = 9.3, votes = 3_251_848, source = "mdblist"),
            providers = TmdbTitleWatchProvidersResponse(
                results = mapOf(
                    REGION_SA to TmdbRegionProvidersDto(
                        link = "https://www.themoviedb.org/movie/278/watch?locale=SA",
                        flatrate = listOf(TmdbProviderDto(providerId = 8, providerName = "Netflix")),
                        rent = listOf(TmdbProviderDto(providerId = 2, providerName = "Apple TV")),
                    ),
                ),
            ),
            watchmodeLinks = mapOf("Netflix" to "https://www.netflix.com/title/278"),
            fetchedAt = 42L,
        )

        val details = payload.toDomain("movie")

        assertThat(details.title).isEqualTo("The Shawshank Redemption")
        assertThat(details.runtime).isEqualTo(142)
        assertThat(details.genres.map { it.name }).containsExactly("دراما")
        assertThat(details.imdbRating?.rating).isEqualTo(9.3)
        assertThat(details.imdbRating?.votes).isEqualTo(3_251_848)
        assertThat(details.imdbRating?.source).isEqualTo("mdblist")
        assertThat(details.providers.map { it.name to it.category })
            .containsExactly("Netflix" to "flatrate", "Apple TV" to "rent")
        assertThat(details.providers.first { it.name == "Netflix" }.link)
            .isEqualTo("https://www.netflix.com/title/278")
        assertThat(details.providers.first { it.name == "Apple TV" }.link).isNull()
        assertThat(details.fetchedAt).isEqualTo(42L)
    }

    @Test
    fun `keeps the aggregate when the imdb rating is missing`() {
        val payload = CachedDetailsPayload(
            details = TmdbDetailsResponse(id = 1, title = "X"),
            imdbRating = ImdbRatingResponse(error = "Rating not found"),
            fetchedAt = 1L,
        )

        val details = payload.toDomain("movie")

        assertThat(details.imdbRating).isNull()
        assertThat(details.title).isEqualTo("X")
        assertThat(details.providers).isEmpty()
    }

    @Test
    fun `keeps only youtube videos and dedupes the gallery`() {
        val payload = CachedDetailsPayload(
            details = TmdbDetailsResponse(
                id = 2,
                title = "Y",
                videos = TmdbVideosDto(
                    results = listOf(
                        TmdbVideoDto(key = "aaa", site = "YouTube", type = "Trailer", official = true),
                        TmdbVideoDto(key = "aaa", site = "YouTube", type = "Trailer"),
                        TmdbVideoDto(key = "bbb", site = "Vimeo", type = "Trailer"),
                        TmdbVideoDto(key = "ccc", site = "YouTube", type = "Behind the Scenes"),
                    ),
                ),
                images = TmdbImagesDto(
                    backdrops = listOf(
                        TmdbImageDto(filePath = "/b1.jpg", voteAverage = 5.0),
                        TmdbImageDto(filePath = "/b1.jpg", voteAverage = 3.0),
                    ),
                    stills = listOf(TmdbImageDto(filePath = "/s1.jpg", voteAverage = 9.0)),
                ),
            ),
            fetchedAt = 1L,
        )

        val details = payload.toDomain("movie")

        assertThat(details.videos.map { it.key }).containsExactly("aaa")
        assertThat(details.images.map { it.filePath }).containsExactly("/s1.jpg", "/b1.jpg").inOrder()
    }

    @Test
    fun `sorts seasons and episodes and drops specials`() {
        val payload = CachedDetailsPayload(
            details = TmdbDetailsResponse(
                id = 3,
                name = "Z",
                seasons = listOf(
                    TmdbSeasonSummaryDto(id = 2, seasonNumber = 2, episodeCount = 2),
                    TmdbSeasonSummaryDto(id = 0, seasonNumber = 0, episodeCount = 1),
                    TmdbSeasonSummaryDto(id = 1, seasonNumber = 1, episodeCount = 3),
                ),
            ),
            fetchedAt = 1L,
        )
        val season = TmdbSeasonResponse(
            seasonNumber = 2,
            episodes = listOf(
                TmdbEpisodeDto(id = 2, episodeNumber = 2, seasonNumber = 2),
                TmdbEpisodeDto(id = 1, episodeNumber = 1, seasonNumber = 2),
            ),
        )

        assertThat(payload.toDomain("tv").seasons.map { it.seasonNumber })
            .containsExactly(1, 2)
            .inOrder()
        assertThat(season.toDomain().episodes.map { it.episodeNumber })
            .containsExactly(1, 2)
            .inOrder()
    }

    private companion object {
        const val REGION_SA = "SA"
    }
}
