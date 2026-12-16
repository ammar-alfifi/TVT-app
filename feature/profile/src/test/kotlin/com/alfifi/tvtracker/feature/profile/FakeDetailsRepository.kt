package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.AgeRating
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Details by exact media reference; everything the shared profile never calls stays inert. */
internal class FakeDetailsRepository : DetailsRepository {

    /** `"$mediaType:$mediaId"` → the details a refresh answers with. */
    val detailsByRef = mutableMapOf<String, MediaDetails>()

    fun put(
        mediaType: String,
        mediaId: Long,
        title: String,
        posterPath: String?,
        releaseDate: String?,
        backdropPath: String? = null,
        imdbRating: Double? = null,
        genreIds: List<Int> = emptyList(),
        ageRating: String? = null,
        runtimeMinutes: Int? = null,
        cast: List<CastMember> = emptyList(),
    ) {
        detailsByRef["$mediaType:$mediaId"] = sampleDetails(
            mediaId = mediaId,
            mediaType = mediaType,
            title = title,
            posterPath = posterPath,
            releaseDate = releaseDate,
            backdropPath = backdropPath,
            imdbRating = imdbRating,
            genreIds = genreIds,
            ageRating = ageRating,
            runtimeMinutes = runtimeMinutes,
            cast = cast,
        )
    }

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? = detailsByRef["$mediaType:$mediaId"]

    /** `(mediaId, seasonNumber)` → the season a refresh answers with. */
    val seasonsByRef = mutableMapOf<Pair<Long, Int>, SeasonDetails>()

    fun putSeason(mediaId: Long, seasonNumber: Int, season: SeasonDetails) {
        seasonsByRef[mediaId to seasonNumber] = season
    }

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = emptyFlow()

    override suspend fun season(mediaId: Long, seasonNumber: Int, force: Boolean): SeasonDetails =
        seasonsByRef[mediaId to seasonNumber] ?: SeasonDetails(
            seasonNumber = seasonNumber,
            name = null,
            overview = null,
            posterPath = null,
            episodes = emptyList(),
        )

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = emptyFlow()

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = Unit

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = Unit

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) = Unit

    override suspend fun setRating(media: MediaSummary, rating: Double?) = Unit

    override suspend fun setReview(media: MediaSummary, review: String?) = Unit

    override suspend fun rememberTitle(media: MediaSummary) = Unit

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = emptyFlow()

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
    ) = Unit

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) = Unit

    override suspend fun watchedEpisodeCount(showId: Long): Int = 0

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
    ) = Unit

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = emptyFlow()

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = Unit

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = null
}

internal fun sampleDetails(
    mediaId: Long,
    mediaType: String,
    title: String,
    posterPath: String?,
    releaseDate: String?,
    backdropPath: String? = null,
    imdbRating: Double? = null,
    genreIds: List<Int> = emptyList(),
    ageRating: String? = null,
    runtimeMinutes: Int? = null,
    cast: List<CastMember> = emptyList(),
): MediaDetails = MediaDetails(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = null,
    tagline = null,
    overview = null,
    posterPath = posterPath,
    backdropPath = backdropPath,
    releaseDate = releaseDate,
    runtime = runtimeMinutes,
    status = null,
    homepage = null,
    genres = genreIds.map { genreId -> Genre(id = genreId, name = "genre-$genreId") },
    externalIds = null,
    imdbRating = imdbRating?.let { score -> ImdbRating(rating = score, votes = null, source = null) },
    ageRating = ageRating?.let { display ->
        AgeRating(certification = display, display = display, isMature = false)
    },
    numberOfSeasons = null,
    numberOfEpisodes = null,
    seasons = emptyList(),
    cast = cast,
    crew = emptyList(),
    videos = emptyList(),
    images = emptyList(),
    recommendations = emptyList(),
    reviews = emptyList(),
    providers = emptyList(),
    networks = emptyList(),
    fetchedAt = 0L,
)
