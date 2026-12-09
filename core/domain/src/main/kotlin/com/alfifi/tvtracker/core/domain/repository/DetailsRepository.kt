package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.EpisodeMark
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
 *
 * Titles come back in the language the user picked in settings; the repositories read it from
 * `TmdbLanguage`, so no caller can pass a language that disagrees with the preference.
 */
@Suppress("TooManyFunctions") // cohesive details + personal-tracking contract.
interface DetailsRepository {

    /** Cached aggregate for the title, or `null` until the first successful fetch. */
    fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?>

    /**
     * Refetches and caches the aggregate. No-op (returns the cached value) while the cache is
     * fresh unless [force] is set; keeps the cache and returns it when the network fails.
     */
    suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean = false,
    ): MediaDetails?

    /** Episodes of one season (cached offline-first like the title aggregate). */
    suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        force: Boolean = false,
    ): SeasonDetails

    fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?>

    suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean)

    suspend fun setLiked(media: MediaSummary, liked: Boolean)

    /**
     * Title-level "تمت مشاهدته" flag (the web's `watched_<id>` / `watched_tv_<id>`).
     *
     * [watchedAt] lets a bulk completion record when the title was actually finished (including a
     * past date for a series watched long ago); null means "now".
     */
    suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long? = null)

    suspend fun setRating(media: MediaSummary, rating: Double?)

    /**
     * The private note attached to the title's global personal row.
     *
     * The library's pinned lists edit the global rating/like/review, not a per-list copy, so the
     * review they show and save is this one.
     */
    suspend fun setReview(media: MediaSummary, review: String?)

    /**
     * The sheet's whole personal record (rating + like + review) in one write: a failure in
     * the middle must never leave a half-saved record. The default splits it for fakes; the
     * production implementation is a single transaction.
     */
    suspend fun setPersonal(media: MediaSummary, rating: Double?, isLiked: Boolean, review: String?) {
        setRating(media, rating)
        setLiked(media, isLiked)
        setReview(media, review)
    }

    /**
     * Stores the title's metadata without changing any personal flag.
     *
     * Used when an episode is logged watched: the episode row has no show title or poster, and the
     * watch log would otherwise show an unnamed episode. Creating the row also lets profile stats
     * compute the show's runtime and genres from the episodes the user watched.
     */
    suspend fun rememberTitle(media: MediaSummary)

    /** Watched/rating state of every tracked episode of [showId], keyed by season+episode. */
    fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>>

    /**
     * Marks one episode watched/unwatched. [seasonTotal] is the season's episode count (when known)
     * so the library can tell a completed season from a partially-watched one; [stillPath] is the
     * episode's own TMDB still, kept so the profile can show the episode's image offline.
     */
    suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        watched: Boolean,
        seasonTotal: Int? = null,
        watchedAt: Long? = null,
        stillPath: String? = null,
    )

    /**
     * Writes many episodes in one transaction — a season, a whole series, or everything up to an
     * episode. The single-episode call above is one of these.
     *
     * One transaction per batch, not per episode: a bulk action either lands whole or not at all,
     * and a series completed in one tap cannot leave a half-marked history behind. Marking any
     * episode watched also clears the whole-series completion flag (see [setEpisodeWatched]).
     */
    suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long? = null,
    )

    /** Episodes of [showId] currently marked watched — the authority the UI completes a series by. */
    suspend fun watchedEpisodeCount(showId: Long): Int

    /**
     * Writes the episode's whole personal record — the sheet's rating, like and review — in one
     * row update, so saving a review cannot race the rating into a second write.
     */
    suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    )

    fun observeIsFavoritePerson(personId: Long): Flow<Boolean>

    suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean)

    /** IMDb parents guide for a title, or `null` when unavailable (UI falls back to the IMDb link). */
    suspend fun parentsGuide(imdbId: String): ParentsGuide?

    /**
     * Flags the title watched when every episode the store counts is now watched.
     *
     * The one completion rule: marking the last unwatched episode finishes the series the same
     * way from every write path on the details screen. The count comes from
     * [watchedEpisodeCount] (Room), never from a caller's possibly
     * stale UI state, so a series cannot complete one episode early.
     */
    suspend fun completeIfAllEpisodesWatched(media: MediaSummary, totalEpisodes: Int?) {
        val total = totalEpisodes?.takeIf { it > 0 } ?: return
        if (watchedEpisodeCount(media.mediaId) >= total) {
            setWatched(media, watched = true)
        }
    }
}
