package com.alfifi.tvtracker.feature.details

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeDetailsRepository()

    private fun viewModel() = DetailsViewModel(repository)

    @Test
    fun `loads the cached details and clears loading`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        assertThat(viewModel.uiState.value.details).isNotNull()
        assertThat(viewModel.uiState.value.loading).isFalse()
        assertThat(viewModel.uiState.value.error).isFalse()
    }

    @Test
    fun `reports an error when there is no cache and the refresh fails`() = runTest(testDispatcher) {
        repository.refreshResult = null

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        assertThat(viewModel.uiState.value.details).isNull()
        assertThat(viewModel.uiState.value.error).isTrue()
    }

    @Test
    fun `watchlist and rating toggles write through`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onToggleWatchlist()
        viewModel.onSetRating(4.0)

        assertThat(repository.watchlistCalls).containsExactly(MEDIA_ID to true)
        assertThat(repository.ratingCalls).containsExactly(4.0)
    }

    @Test
    fun `watched toggle writes the title-level flag`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onToggleWatchStatus()

        assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
    }

    @Test
    fun `episode watched toggle writes through with the flipped value`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        val episode = EpisodeItem(
            episodeId = 55,
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Episode 2",
            overview = null,
            stillPath = null,
            airDate = null,
            runtime = null,
            voteAverage = null,
        )
        viewModel.onToggleEpisodeWatch(episode)

        assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
        assertThat(repository.episodeSeasonTotals).containsExactly(SEASON_EPISODE_COUNT)
    }

    @Test
    fun `a series selects and loads its first season`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(1)
        assertThat(repository.seasonRequests).containsExactly(1)
        assertThat(viewModel.uiState.value.seasons).containsKey(1)
    }

    @Test
    fun `selecting a season loads it once and caches it`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onSelectSeason(2)
        viewModel.onSelectSeason(1)
        viewModel.onSelectSeason(2)

        assertThat(repository.seasonRequests).containsExactly(1, 2).inOrder()
        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(2)
    }

    @Test
    fun `episode progress is exposed for the header stats`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 1, isWatched = true, userRating = null),
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 2, isWatched = true, userRating = 5.0),
        )
        val viewModel = viewModel()

        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        viewModel.uiState.test {
            assertThat(expectMostRecentItem().watchedEpisodes).isEqualTo(2)
        }
    }

    private fun movieDetails() = MediaDetails(
        mediaId = MEDIA_ID,
        mediaType = MEDIA_TYPE,
        title = "The Shawshank Redemption",
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = null,
        backdropPath = null,
        voteAverage = 8.7,
        voteCount = 100,
        releaseDate = "1994-09-23",
        runtime = 142,
        status = "Released",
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
        similar = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 1L,
    )

    private fun seriesDetails() = movieDetails().copy(
        mediaType = MEDIA_TYPE_TV,
        title = "Breaking Bad",
        runtime = 45,
        numberOfSeasons = 2,
        numberOfEpisodes = 5,
        seasons = listOf(
            seasonSummary(number = 1, episodes = 3),
            seasonSummary(number = 2, episodes = 2),
        ),
    )

    private fun seasonSummary(number: Int, episodes: Int) = SeasonSummary(
        seasonNumber = number,
        name = "Season $number",
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodes,
    )

    private companion object {
        const val MEDIA_ID = 1396L
        const val MEDIA_TYPE = "movie"
        const val MEDIA_TYPE_TV = "tv"
    }
}

private const val SEASON_EPISODE_COUNT = 2

private class FakeDetailsRepository : DetailsRepository {

    private val detailsFlow = MutableStateFlow<MediaDetails?>(null)
    private val userFlow = MutableStateFlow<UserMediaState?>(null)
    val episodeStates = MutableStateFlow<List<EpisodeWatchState>>(emptyList())

    var refreshResult: MediaDetails? = null
    val watchlistCalls = mutableListOf<Pair<Long, Boolean>>()
    val watchedCalls = mutableListOf<Pair<Long, Boolean>>()
    val ratingCalls = mutableListOf<Double?>()
    val reviewCalls = mutableListOf<String?>()
    val episodeWatchedCalls = mutableListOf<Triple<Int, Int, Boolean>>()
    val episodeSeasonTotals = mutableListOf<Int?>()
    val seasonRequests = mutableListOf<Int>()

    override fun observeDetails(mediaType: String, mediaId: Long, language: String): Flow<MediaDetails?> =
        detailsFlow

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
        force: Boolean,
    ): MediaDetails? {
        refreshResult?.let { detailsFlow.value = it }
        return refreshResult
    }

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        language: String,
        force: Boolean,
    ): SeasonDetails {
        seasonRequests += seasonNumber
        return SeasonDetails(
            seasonNumber = seasonNumber,
            name = null,
            overview = null,
            posterPath = null,
            episodes = (1..SEASON_EPISODE_COUNT).map { number ->
                EpisodeItem(
                    episodeId = seasonNumber * 100L + number,
                    seasonNumber = seasonNumber,
                    episodeNumber = number,
                    name = "Episode $number",
                    overview = null,
                    stillPath = null,
                    airDate = null,
                    runtime = null,
                    voteAverage = null,
                )
            },
        )
    }

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = userFlow

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) {
        watchlistCalls += media.mediaId to inWatchlist
        userFlow.value = UserMediaState(
            mediaId = media.mediaId,
            mediaType = media.mediaType,
            userRating = userFlow.value?.userRating,
            review = userFlow.value?.review,
            isLiked = userFlow.value?.isLiked == true,
            isInWatchlist = inWatchlist,
        )
    }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = Unit

    override suspend fun setWatched(media: MediaSummary, watched: Boolean) {
        watchedCalls += media.mediaId to watched
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) {
        ratingCalls += rating
    }

    override suspend fun setReview(media: MediaSummary, review: String?) {
        reviewCalls += review
    }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = episodeStates

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
    ) {
        episodeWatchedCalls += Triple(seasonNumber, episodeNumber, watched)
        episodeSeasonTotals += seasonTotal
    }

    override suspend fun setEpisodeRating(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
    ) = Unit

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = flowOf(false)

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = Unit
}
