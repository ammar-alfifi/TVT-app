package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry

/**
 * The horizontal rails of the account tab.
 *
 * They are a separate state from [ProfileUiState] on purpose: the identity/stats surface is a
 * profile concern, while these rails are projections of the library. Keeping them apart lets the
 * header render immediately while Room aggregates the rails, and it keeps the existing profile
 * holder free of the library repository.
 */
data class ProfileSections(
    /** False until the first combined emission, so rails show skeletons instead of empty states. */
    val loaded: Boolean = false,
    /** Watched titles the user liked — the app's version of Trakt's favourites. */
    val favorites: List<LibraryEntry> = emptyList(),
    val history: List<WatchLogEntry> = emptyList(),
    /** Recently watched episodes, each with its own still — the rail the log cannot show them in. */
    val episodes: List<ProfileEpisode> = emptyList(),
    val continueWatching: List<ContinueWatchingShow> = emptyList(),
    val ratings: List<LibraryEntry> = emptyList(),
    /** Episodes the user scored themselves — the episode half of «تقييماتي». */
    val ratedEpisodes: List<RatedEpisode> = emptyList(),
    val reviews: List<LibraryEntry> = emptyList(),
    val watchlist: List<LibraryEntry> = emptyList(),
)

/**
 * One watched episode, drawn the way the account tab needs it: the episode's still as the artwork
 * and its show as the title/identity the card opens.
 */
data class ProfileEpisode(
    val showId: Long,
    val mediaType: String,
    val showTitle: String,
    val showPosterPath: String?,
    val showBackdropPath: String?,
    val season: Int,
    val episode: Int,
    val episodeTitle: String?,
    val stillPath: String?,
    val watchedAt: Long?,
    val userRating: Double?,
) {

    /** One viewing target once, matching the watch log's identity. */
    val key: String get() = "episode:$mediaType:$showId:$season:$episode"

    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = showId,
        mediaType = mediaType,
        title = showTitle,
        originalTitle = null,
        posterPath = showPosterPath,
        backdropPath = showBackdropPath,
        overview = null,
        releaseDate = null,
    )
}
