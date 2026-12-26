package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The derived values the screen reads while scrolling — watched count, next-up, the effective
 * watched flag and the selected season's progress — are computed once per state change, keyed on
 * `details`, `episodeStates`, `seasons` and `userState`. These tests pin those keys.
 */
class DetailsUiStateDerivedTest {

    @Test
    fun `the watched count covers every loaded season`() {
        val state = state().withDerived()

        assertThat(state.watchedEpisodes).isEqualTo(3)
    }

    @Test
    fun `a series whose episodes are all watched is effectively watched without its own flag`() {
        val allWatched = mapOf(
            1 to mapOf(1 to watched(1), 2 to watched(2)),
            2 to mapOf(1 to watched(1), 2 to watched(2)),
        )

        val derived = state(episodeStates = allWatched, numberOfEpisodes = 2).withDerived()

        // The regular-season spine (2 + 2 here) is the total, not the stale stored TMDB value.
        assertThat(derived.watched).isFalse()
        assertThat(derived.effectivelyWatched).isTrue()
    }

    @Test
    fun `a stale TMDB total never overrides the regular-season spine`() {
        val state = state(numberOfEpisodes = 99).withDerived()

        assertThat(state.details?.regularEpisodeTotal()).isEqualTo(4)
    }

    @Test
    fun `the effective watched flag follows the stored flag`() {
        val derived = state(
            episodeStates = mapOf(1 to mapOf(1 to watched(1))),
            numberOfEpisodes = 2,
            userState = userState(watched = true),
        ).withDerived()

        assertThat(derived.watched).isTrue()
        assertThat(derived.effectivelyWatched).isTrue()
    }

    @Test
    fun `next up stays empty until something has been watched`() {
        val state = state(episodeStates = mapOf(1 to mapOf(1 to unwatched(1)))).withDerived()

        assertThat(state.nextUp).isNull()
        assertThat(state.effectivelyWatched).isFalse()
    }

    @Test
    fun `next up is offered after the first episode is watched`() {
        val state = state(episodeStates = mapOf(1 to mapOf(1 to watched(1)))).withDerived()

        assertThat(state.nextUp?.seasonNumber).isEqualTo(1)
        assertThat(state.nextUp?.episodeNumber).isEqualTo(2)
    }

    @Test
    fun `the season progress is computed for the selected season only`() {
        val state = state(
            selectedSeason = 2,
            seasons = mapOf(
                1 to loadedSeason(1, episodes = 2),
                2 to loadedSeason(2, episodes = 2),
            ),
            episodeStates = mapOf(2 to mapOf(1 to watched(1))),
        ).withDerived()

        assertThat(state.selectedSeasonProgress?.watched).isEqualTo(1)
        assertThat(state.selectedSeasonProgress?.total).isEqualTo(2)
    }

    @Test
    fun `nothing loaded means no season progress to show`() {
        val state = state(selectedSeason = 1).withDerived()

        assertThat(state.selectedSeasonProgress).isNull()
    }

    private fun state(
        episodeStates: Map<Int, Map<Int, EpisodeWatchState>> = mapOf(
            1 to mapOf(1 to watched(1), 2 to watched(2)),
            2 to mapOf(1 to watched(1)),
        ),
        selectedSeason: Int? = 1,
        seasons: Map<Int, SeasonDetails> = emptyMap(),
        numberOfEpisodes: Int = 4,
        userState: UserMediaState? = null,
    ) = DetailsUiState(
        mediaType = "tv",
        mediaId = 1L,
        loading = false,
        details = details(numberOfEpisodes),
        userState = userState,
        episodeStates = episodeStates,
        seasons = seasons,
        selectedSeason = selectedSeason,
    )

    private fun details(numberOfEpisodes: Int) = MediaDetails(
        mediaId = 1L,
        mediaType = "tv",
        title = "Show",
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = null,
        backdropPath = null,
        releaseDate = null,
        runtime = 45,
        status = null,
        homepage = null,
        genres = emptyList(),
        externalIds = null,
        imdbRating = null,
        numberOfSeasons = 2,
        numberOfEpisodes = numberOfEpisodes,
        seasons = listOf(summary(1, 2), summary(2, 2)),
        cast = emptyList(),
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 1L,
    )

    private fun userState(watched: Boolean) = UserMediaState(
        mediaId = 1L,
        mediaType = "tv",
        userRating = null,
        review = null,
        isLiked = false,
        isInWatchlist = false,
        isWatched = watched,
    )

    private fun summary(number: Int, episodes: Int) = SeasonSummary(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodes,
        numbers = (1..episodes).toList(),
    )

    private fun loadedSeason(number: Int, episodes: Int) = SeasonDetails(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        episodes = (1..episodes).map { episode(number, it) },
    )

    private fun episode(season: Int, number: Int) = EpisodeItem(
        episodeId = season * 100L + number,
        seasonNumber = season,
        episodeNumber = number,
        name = "Episode $number",
        overview = null,
        stillPath = null,
        airDate = null,
        runtime = 45,
    )

    private fun watched(number: Int) = EpisodeWatchState(
        seasonNumber = 1,
        episodeNumber = number,
        isWatched = true,
        userRating = null,
    )

    private fun unwatched(number: Int) = EpisodeWatchState(
        seasonNumber = 1,
        episodeNumber = number,
        isWatched = false,
        userRating = null,
    )
}
