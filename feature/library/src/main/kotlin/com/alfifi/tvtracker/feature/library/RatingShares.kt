package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.ui.share.RatingShare

/** Maps the library's tracked works onto the one rating-share payload, work or episode. */
fun LibraryEntry.toRatingShare(): RatingShare? {
    if (userRating == null && review.isNullOrBlank()) return null
    return RatingShare.Work(
        title = title,
        isSeries = isSeries,
        myRating = userRating,
        imdbRating = imdbRating?.takeIf { it > 0.0 },
        review = review,
    )
}

/** Maps one rich list row onto the rating payload its own key identifies. */
fun ListItem.toRatingShare(): RatingShare? {
    if (personalRating == null && review.isNullOrBlank()) return null
    return when (val ref = parseListItemKey(itemKey)) {
        is ListItemRef.Movie -> RatingShare.Work(
            title = title,
            isSeries = false,
            year = meta?.year?.takeIf { it > 0 }?.toString(),
            myRating = personalRating,
            imdbRating = meta?.rating?.takeIf { it > 0.0 },
            review = review,
        )

        is ListItemRef.Series -> RatingShare.Work(
            title = title,
            isSeries = true,
            year = meta?.year?.takeIf { it > 0 }?.toString(),
            myRating = personalRating,
            imdbRating = meta?.rating?.takeIf { it > 0.0 },
            review = review,
        )

        is ListItemRef.Episode -> RatingShare.Episode(
            showTitle = workTitle?.takeIf { it.isNotBlank() } ?: title,
            season = ref.seasonNumber,
            episode = ref.episodeNumber,
            episodeTitle = title.takeIf {
                !workTitle.isNullOrBlank() && it != workTitle
            },
            myRating = personalRating,
            review = review,
        )

        is ListItemRef.Season -> RatingShare.Work(
            title = listOfNotNull(workTitle?.takeIf { it.isNotBlank() }, title)
                .distinct()
                .joinToString(" · "),
            isSeries = true,
            year = meta?.year?.takeIf { it > 0 }?.toString(),
            myRating = personalRating,
            imdbRating = meta?.rating?.takeIf { it > 0.0 },
            review = review,
        )

        is ListItemRef.Person, is ListItemRef.Character, null -> null
    }
}

/** Maps one scored episode from the ratings stream onto the episode text payload. */
fun RatedEpisode.toRatingShare(fallbackShowTitle: String = ""): RatingShare? {
    if (rating == null && review.isNullOrBlank()) return null
    return RatingShare.Episode(
        showTitle = showTitle.ifBlank { fallbackShowTitle.ifBlank { episodeTitle.orEmpty() } },
        season = season,
        episode = episode,
        episodeTitle = episodeTitle?.takeIf { it.isNotBlank() },
        myRating = rating,
        review = review,
    )
}
