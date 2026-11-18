package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState

/** Everything the details screen renders, derived from the cached aggregate + personal state. */
data class DetailsUiState(
    val mediaType: String = "movie",
    val mediaId: Long = 0L,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val details: MediaDetails? = null,
    val userState: UserMediaState? = null,
    /** episodeStates[season][episode] — O(1) lookup while rendering the episode list. */
    val episodeStates: Map<Int, Map<Int, EpisodeWatchState>> = emptyMap(),
    val seasons: Map<Int, SeasonDetails> = emptyMap(),
    val selectedSeason: Int? = null,
    val seasonLoading: Boolean = false,
    /** episodeRatings[season][episode] — IMDb first (MODIFICATIONS §1). */
    val episodeRatings: Map<Int, Map<Int, RatingValue>> = emptyMap(),
    /**
     * Seasons whose IMDb episode ratings the network could not answer. Published only from the
     * request path (a stored season still paints), and cleared only by a successful re-request.
     */
    val episodeRatingsFailedSeasons: Set<Int> = emptySet(),
    /** IMDb parents guide, or null when unavailable (falls back to the external IMDb link). */
    val parentsGuide: ParentsGuide? = null,
    val parentsGuideImdbId: String? = null,
    /** True when an adult-flagged title is opened while the adult filter is on (MODIFICATIONS §5.3). */
    val blocked: Boolean = false,
    /** Raw subscription flag, surfaced through [subscribed]. */
    val subscriptionSubscribed: Boolean = false,
    /** Custom artwork for this title, or null while it uses its TMDB poster. */
    val customPosterUrl: String? = null,
    /** TMDB posters offered by the artwork picker. */
    val posterChoices: List<ImageChoice> = emptyList(),
    val posterChoicesLoading: Boolean = false,
    val posterChoicesFailed: Boolean = false,
    /** A bulk series completion is downloading its seasons and writing their episodes. */
    val bulkWorking: Boolean = false,
    val bulkDone: Int = 0,
    val bulkTotal: Int = 0,
    /** True while [bulkWorking] is clearing an existing completion instead of creating one. */
    val bulkUncompleting: Boolean = false,
    /**
     * The episode whose rating sheet is open: set by the post-watch prompt or by the row's menu.
     * Null when no sheet is shown.
     */
    val ratingSheetEpisode: EpisodeItem? = null,
    /** The title's own feedback sheet (rating, favorite flag and review), opened from the hero. */
    val titleRatingOpen: Boolean = false,
) {

    val isSeries: Boolean get() = details?.isSeries == true

    val watchlist: Boolean get() = userState?.isInWatchlist == true

    val watched: Boolean get() = userState?.isWatched == true

    val liked: Boolean get() = userState?.isLiked == true

    val userRating: Double? get() = userState?.userRating

    /** Whether the user follows this title for season/episode notifications. */
    val subscribed: Boolean get() = subscriptionSubscribed

    /** Watched/total episodes across the loaded seasons, for the header stats line. */
    val watchedEpisodes: Int get() = episodeStates.values.sumOf { season -> season.values.count { it.isWatched } }

    /**
     * The episode to offer next. Null for a series nobody started (its first season is already the
     * obvious place), and for a finished or not-yet-loaded one.
     */
    val nextUp: NextUp?
        get() = if (isSeries && watchedEpisodes > 0) {
            details?.let { EpisodeResume.nextUp(it.seasons, episodeStates, seasons) }
        } else {
            null
        }

    /**
     * A series whose every episode is watched is watched even if its own flag was never written
     * (an import or a seed can produce that). The header action then agrees with the progress.
     */
    val effectivelyWatched: Boolean
        get() = watched || (
            isSeries &&
                (details?.numberOfEpisodes ?: 0) > 0 &&
                watchedEpisodes >= (details?.numberOfEpisodes ?: 0)
            )
}

/** Detached snapshot of the aggregate, used for the personal-action writes and "add to list". */
internal fun MediaDetails.toSummary(): MediaSummary = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = originalTitle,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    releaseDate = releaseDate,
    imdbRating = imdbRating?.rating,
    ratingSource = imdbRating?.let { RatingSource.IMDB },
    genreIds = genres.map { it.id },
    runtimeMinutes = runtime,
)
