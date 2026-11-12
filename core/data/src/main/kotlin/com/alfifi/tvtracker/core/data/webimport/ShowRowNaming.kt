package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository

/**
 * Gives a series a row of its own, holding only what the details API knows.
 *
 * A backup can carry an episode — its date, score, heart and review — without any record of the
 * series it belongs to, and every screen that draws an episode joins on that row: no row means a
 * card titled «مسلسل» with no artwork. Both the import and the later repair pass come here, so a
 * restored library names its shows the same way whichever path got there first.
 *
 * No decision is written: the row carries no watch, watchlist, heart or score, so the series never
 * surfaces in the library as something the user chose.
 */
internal suspend fun UserMediaDao.ensureShowNamed(
    detailsRepository: DetailsRepository,
    showId: Long,
    mediaType: String,
): Boolean {
    val existing = get(showId, mediaType)
    val details = if (existing.needsName()) {
        runCatching { detailsRepository.refreshDetails(mediaType, showId) }.getOrNull()
    } else {
        null
    }
    val named = details != null && details.title.isNotBlank()
    if (named) {
        upsert(
            UserMediaEntity(
                mediaId = showId,
                mediaType = mediaType,
                title = details.title,
                posterPath = details.posterPath ?: existing?.posterPath,
                backdropPath = details.backdropPath ?: existing?.backdropPath,
                userRating = existing?.userRating,
                review = existing?.review,
                isLiked = existing?.isLiked ?: false,
                isInWatchlist = existing?.isInWatchlist ?: false,
                isWatched = existing?.isWatched ?: false,
                watchedAt = existing?.watchedAt,
                releaseDate = details.releaseDate ?: existing?.releaseDate,
                imdbRating = existing?.imdbRating,
                ratingSource = existing?.ratingSource,
                ratedAt = existing?.ratedAt,
                isAdult = existing?.isAdult ?: false,
                genres = existing?.genres,
                runtimeMinutes = details.runtime ?: existing?.runtimeMinutes,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }
    return named
}

/**
 * True when the row cannot name its title yet: absent, blank, or still holding the raw web key
 * («tv:1396») that an import writes before enrichment runs.
 */
internal fun UserMediaEntity?.needsName(): Boolean {
    if (this == null || title.isBlank()) return true
    return WEB_KEY.matches(title)
}

private val WEB_KEY = Regex("^(tv|movie):\\d{1,12}$")
