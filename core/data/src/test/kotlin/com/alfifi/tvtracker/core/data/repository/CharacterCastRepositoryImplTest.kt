package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ExternalIds
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.network.api.TvMazeApi
import com.alfifi.tvtracker.core.network.model.TvMazeCastDto
import com.alfifi.tvtracker.core.network.model.TvMazeCharacterDto
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.network.model.TvMazeImageDto
import com.alfifi.tvtracker.core.network.model.TvMazePersonDto
import com.alfifi.tvtracker.core.network.model.TvMazeShowDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * The cast contract behind «شخصيات»: TMDB names the credit, TVmaze supplies the character's own
 * portrait, and a movie never pays for a TVmaze request it cannot use.
 */
class CharacterCastRepositoryImplTest {

    private val details = FakeDetailsRepository()
    private val tvMaze = FakeTvMazeApi()
    private val repository = CharacterCastRepositoryImpl(details, tvMaze)

    @Test
    fun `a series character gets its TVmaze portrait, matched by actor name`() = runTest {
        details.work = work(
            imdbId = "tt0903747",
            cast = listOf(CastMember(1, "Bryan Cranston", "Walter White", "/bryan.jpg", 0)),
        )
        tvMaze.shows["tt0903747"] = TvMazeShowDto(id = 7, name = "Breaking Bad")
        tvMaze.castByShow[7] = listOf(
            mazeCast(
                actor = "Bryan Cranston",
                role = "Walter White",
                characterImage = TvMazeImageDto(
                    medium = "https://tv/medium.jpg",
                    original = "https://tv/original.jpg",
                ),
            ),
        )

        val cast = repository.cast(mediaId = SHOW_ID, isMovie = false)

        assertThat(cast).hasSize(1)
        assertThat(cast!!.single().characterName).isEqualTo("Walter White")
        assertThat(cast.single().actorName).isEqualTo("Bryan Cranston")
        assertThat(cast.single().characterImageUrl).isEqualTo("https://tv/original.jpg")
        assertThat(cast.single().actorProfilePath).isEqualTo("/bryan.jpg")
    }

    @Test
    fun `matching falls back to the role name when the two services spell the actor differently`() =
        runTest {
            details.work = work(
                imdbId = "tt0903747",
                cast = listOf(CastMember(1, "Bryan Cranston", "Walter White", "/bryan.jpg", 0)),
            )
            tvMaze.shows["tt0903747"] = TvMazeShowDto(id = 7)
            tvMaze.castByShow[7] = listOf(
                mazeCast(
                    actor = "Bryan Lee Cranston",
                    role = "Walter White",
                    characterImage = TvMazeImageDto(medium = "https://tv/medium.jpg"),
                ),
            )

            val cast = repository.cast(mediaId = SHOW_ID, isMovie = false)

            assertThat(cast!!.single().characterImageUrl).isEqualTo("https://tv/medium.jpg")
        }

    @Test
    fun `the show is found by original title when TMDB has no IMDb id`() = runTest {
        details.work = work(
            imdbId = null,
            originalTitle = "Breaking Bad",
            cast = listOf(CastMember(1, "Bryan Cranston", "Walter White", null, 0)),
        )
        tvMaze.searched["Breaking Bad"] = TvMazeShowDto(id = 7)
        tvMaze.castByShow[7] = listOf(mazeCast("Bryan Cranston", "Walter White", null))

        repository.cast(mediaId = SHOW_ID, isMovie = false)

        assertThat(tvMaze.searchedQueries).containsExactly("Breaking Bad")
    }

    @Test
    fun `a movie keeps the actor profile and never asks TVmaze`() = runTest {
        details.work = work(
            imdbId = "tt0133093",
            cast = listOf(CastMember(2, "Keanu Reeves", "Neo", "/keanu.jpg", 0)),
        )

        val cast = repository.cast(mediaId = 603L, isMovie = true)

        assertThat(cast!!.single().characterImageUrl).isNull()
        assertThat(cast.single().imagePath).isEqualTo("/keanu.jpg")
        assertThat(tvMaze.lookupCalls).isEqualTo(0)
        assertThat(tvMaze.searchCalls).isEqualTo(0)
    }

    @Test
    fun `a work that cannot be read returns null instead of an empty cast`() = runTest {
        details.work = null

        assertThat(repository.cast(mediaId = SHOW_ID, isMovie = false)).isNull()
    }

    @Test
    fun `repeated resolutions of one show reuse the same TVmaze lookup`() = runTest {
        details.work = work(
            imdbId = "tt0903747",
            cast = listOf(
                CastMember(1, "Bryan Cranston", "Walter White", null, 0),
                CastMember(3, "Aaron Paul", "Jesse Pinkman", null, 1),
            ),
        )
        tvMaze.shows["tt0903747"] = TvMazeShowDto(id = 7)
        tvMaze.castByShow[7] = listOf(
            mazeCast("Bryan Cranston", "Walter White", null),
            mazeCast("Aaron Paul", "Jesse Pinkman", null),
        )

        repository.cast(mediaId = SHOW_ID, isMovie = false)
        repository.cast(mediaId = SHOW_ID, isMovie = false)

        assertThat(tvMaze.lookupCalls).isEqualTo(1)
        assertThat(tvMaze.castCalls).isEqualTo(1)
    }

    @Test
    fun `a cancelled TVmaze lookup propagates instead of answering with a cast without portraits`() =
        runTest {
            details.work = work(
                imdbId = "tt0903747",
                cast = listOf(CastMember(1, "Bryan Cranston", "Walter White", "/bryan.jpg", 0)),
            )
            tvMaze.lookupFailure = CancellationException("scope cancelled")

            val deferred = async { repository.cast(mediaId = SHOW_ID, isMovie = false) }
            var thrown: Throwable? = null
            try {
                deferred.await()
            } catch (error: CancellationException) {
                thrown = error
            }

            // Cancellation is never a result: swallowing it answered with the actor-name fallback
            // and let a superseded caller paint that over the newer request's cast.
            assertThat(thrown).isInstanceOf(CancellationException::class.java)
        }

    private fun work(
        imdbId: String?,
        originalTitle: String? = "Breaking Bad",
        cast: List<CastMember>,
    ) = MediaDetails(
        mediaId = SHOW_ID,
        mediaType = "tv",
        title = "Breaking Bad",
        originalTitle = originalTitle,
        tagline = null,
        overview = null,
        posterPath = "/show.jpg",
        backdropPath = null,
        releaseDate = "2008-01-20",
        runtime = 45,
        status = null,
        homepage = null,
        genres = emptyList(),
        externalIds = ExternalIds(imdbId = imdbId),
        imdbRating = null,
        numberOfSeasons = null,
        numberOfEpisodes = null,
        seasons = emptyList(),
        cast = cast,
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 1L,
    )

    private fun mazeCast(
        actor: String,
        role: String,
        characterImage: TvMazeImageDto?,
    ) = TvMazeCastDto(
        person = TvMazePersonDto(id = 1, name = actor),
        character = TvMazeCharacterDto(id = 2, name = role, image = characterImage),
    )

    /** Only [refreshDetails] matters: the repository reads the cached aggregate through it. */
    private class FakeDetailsRepository : DetailsRepository {

        var work: MediaDetails? = null

        override suspend fun refreshDetails(
            mediaType: String,
            mediaId: Long,
            force: Boolean,
        ): MediaDetails? = work

        override fun observeDetails(
            mediaType: String,
            mediaId: Long,
        ): Flow<MediaDetails?> = flowOf(work)

        override suspend fun season(
            mediaId: Long,
            seasonNumber: Int,
            force: Boolean,
        ): SeasonDetails = error("unused")

        override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
            flowOf(null)

        override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = error("unused")

        override suspend fun setLiked(media: MediaSummary, liked: Boolean) = error("unused")

        override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) = error("unused")

        override suspend fun setRating(media: MediaSummary, rating: Double?) = Unit

        override suspend fun setReview(media: MediaSummary, review: String?) = Unit

        override suspend fun rememberTitle(media: MediaSummary) = Unit

        override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> =
            flowOf(emptyList())

        override suspend fun setEpisodeWatched(
            showId: Long,
            mediaType: String,
            seasonNumber: Int,
            episodeNumber: Int,
            episodeId: Long?,
            title: String?,
            watched: Boolean,
            seasonTotal: Int?,
            watchedAt: Long?,
            stillPath: String?,
        ) = error("unused")

        override suspend fun setEpisodeFeedback(
            showId: Long,
            mediaType: String,
            seasonNumber: Int,
            episodeNumber: Int,
            episodeId: Long?,
            title: String?,
            rating: Double?,
            isLiked: Boolean,
            review: String?,
        ) = error("unused")

        override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = flowOf(false)

        override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = error("unused")

        override suspend fun parentsGuide(imdbId: String): ParentsGuide? = error("unused")

        override suspend fun setEpisodesWatched(
            showId: Long,
            mediaType: String,
            episodes: List<EpisodeMark>,
            watched: Boolean,
            watchedAt: Long?,
        ) = error("unused")

        override suspend fun watchedEpisodeCount(showId: Long): Int = error("unused")
    }

    private class FakeTvMazeApi : TvMazeApi {

        val shows = mutableMapOf<String, TvMazeShowDto>()
        val searched = mutableMapOf<String, TvMazeShowDto>()
        val castByShow = mutableMapOf<Long, List<TvMazeCastDto>>()
        val searchedQueries = mutableListOf<String>()
        var lookupCalls = 0
        var searchCalls = 0
        var castCalls = 0
        var lookupFailure: Throwable? = null

        override suspend fun lookupShow(imdbId: String): TvMazeShowDto? {
            lookupCalls++
            lookupFailure?.let { throw it }
            return shows[imdbId]
        }

        override suspend fun searchShow(query: String): TvMazeShowDto? {
            searchCalls++
            searchedQueries += query
            return searched[query]
        }

        override suspend fun cast(id: Long): List<TvMazeCastDto> {
            castCalls++
            return castByShow[id].orEmpty()
        }

        override suspend fun episodes(id: Long): List<TvMazeEpisodeDto> = error("unused")
    }

    private companion object {
        const val SHOW_ID = 1396L
    }
}
