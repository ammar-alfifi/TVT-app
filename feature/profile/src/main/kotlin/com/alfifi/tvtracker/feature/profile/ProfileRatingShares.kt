package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.ui.share.RatingShare

/** The profile's activity cards share the same payload as the library: work or episode. */
fun LibraryEntry.toProfileRatingShare(): RatingShare? {
    if (userRating == null && review.isNullOrBlank()) return null
    return RatingShare.Work(
        title = title,
        isSeries = isSeries,
        myRating = userRating,
        imdbRating = imdbRating?.takeIf { it > 0.0 },
        review = review,
    )
}

/** One scored episode from the profile rail, with the localized fallback show name. */
fun RatedEpisode.toProfileRatingShare(fallbackShow: String): RatingShare? {
    if (rating == null && review.isNullOrBlank()) return null
    return RatingShare.Episode(
        showTitle = showTitle.ifBlank { fallbackShow },
        season = season,
        episode = episode,
        episodeTitle = episodeTitle?.takeIf { it.isNotBlank() },
        myRating = rating,
        review = review,
    )
}
