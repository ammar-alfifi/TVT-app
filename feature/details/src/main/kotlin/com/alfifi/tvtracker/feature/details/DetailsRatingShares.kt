package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.share.RatingShare

/**
 * Builds the text-share payload of one episode rating from the loaded details state. The
 * rating is shared only when there is something personal to show: a score or a review.
 */
object DetailsRatingShares {
    fun episode(details: MediaDetails, state: DetailsUiState, episode: EpisodeItem): RatingShare.Episode? =
        episode(
            details = details,
            state = state,
            season = episode.seasonNumber,
            number = episode.episodeNumber,
            episodeTitle = episode.name,
        )

    fun episode(
        details: MediaDetails,
        state: DetailsUiState,
        season: Int,
        number: Int,
        episodeTitle: String? = state.seasons[season]?.episodes
            ?.firstOrNull { it.episodeNumber == number }
            ?.name,
    ): RatingShare.Episode? {
        val episodeState = state.episodeStates[season]?.get(number)
        val rating = episodeState?.userRating?.takeIf { it.isFinite() && it > 0.0 }
        val review = episodeState?.review?.trim()?.takeIf { it.isNotEmpty() }
        if (rating == null && review == null) return null
        return RatingShare.Episode(
            showTitle = details.title,
            season = season,
            episode = number,
            episodeTitle = episodeTitle?.takeIf { it.isNotBlank() },
            myRating = rating,
            review = review,
        )
    }
}
