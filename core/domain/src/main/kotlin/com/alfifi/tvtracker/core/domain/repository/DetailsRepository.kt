package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import kotlinx.coroutines.flow.Flow

/**
 * Details + personal-tracking surface. Details are offline-first: the cached aggregate is emitted
 * immediately (even with no network) and [refreshDetails] only refetches when it is missing or
 * stale, so "visited once" is enough to browse a title forever.
 */
@Suppress("TooManyFunctions") // cohesive details + personal-tracking contract.
interface DetailsRepository {

    /** Cached aggregate for the title, or `null` until the first successful fetch. */
    fun observeDetails(mediaType: String, mediaId: Long, language: String = "ar"): Flow<MediaDetails?>

    /**
     * Refetches and caches the aggregate. No-op (returns the cached value) while the cache is
     * fresh unless [force] is set; keeps the cache and returns it when the network fails.
     */
    suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        language: String = "ar",
        force: Boolean = false,
    ): MediaDetails?

    /** Episodes of one season (cached offline-first like the title aggregate). */
    suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        language: String = "ar",
        force: Boolean = false,
    ): SeasonDetails

    fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?>

    suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean)

    suspend fun setLiked(media: MediaSummary, liked: Boolean)

    /** Title-level "تمت مشاهدته" flag (the web's `watched_<id>` / `watched_tv_<id>`). */
    suspend fun setWatched(media: MediaSummary, watched: Boolean)

    suspend fun setRating(media: MediaSummary, rating: Double?)

    suspend fun setReview(media: MediaSummary, review: String?)

    /** Watched/rating state of every tracked episode of [showId], keyed by season+episode. */
    fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>>

    /**
     * Marks one episode watched/unwatched. [seasonTotal] is the season's episode count (when known)
     * so the library can tell a completed season from a partially-watched one.
     */
    suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int? = null,
    )

    suspend fun setEpisodeRating(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
    )

    fun observeIsFavoritePerson(personId: Long): Flow<Boolean>

    suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean)

    /** IMDb parents guide for a title, or `null` when unavailable (UI falls back to the IMDb link). */
    suspend fun parentsGuide(imdbId: String): ParentsGuide?
}
