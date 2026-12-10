package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.WEB_KEY
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage

/**
 * Gives a series a row of its own, holding only what the details API knows.
 *
 * A backup can carry an episode — its date, score, heart and review — without any record of the
 * series it belongs to, and every screen that draws an episode joins on that row: no row means a
 * card titled «مسلسل» with no artwork. Both the import and the later repair pass come here, so a
 * restored library names its shows the same way whichever path got there first.
 *
 * No decision is written: the row carries no watch, watchlist, heart or score, so the series never
 * surfaces in the library as something the user chose. An existing row is updated through the
 * naming-only columns, so a write the user made while the fetch was in flight is never overwritten
 * by the snapshot read before it.
 */
internal suspend fun UserMediaDao.ensureShowNamed(
    detailsRepository: DetailsRepository,
    showId: Long,
    mediaType: String,
): Boolean {
    val existing = get(showId, mediaType)
    val details = if (existing.needsName()) {
        runCatchingCancellable { detailsRepository.refreshDetails(mediaType, showId) }.getOrNull()
    } else {
        null
    }
    val named = details != null && details.title.isNotBlank() && details.title != NO_TITLE_PLACEHOLDER
    if (!named) return false
    val now = System.currentTimeMillis()
    if (existing != null) {
        updateShowNaming(
            mediaId = showId,
            mediaType = mediaType,
            title = details.title,
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            releaseDate = details.releaseDate,
            runtimeMinutes = details.runtime,
            lang = TmdbLanguage.title,
            updatedAt = now,
            genreIds = details.genres.map { it.id }.takeIf { it.isNotEmpty() }?.joinToString(","),
            originCountries = details.originCountries.takeIf { it.isNotEmpty() }?.joinToString(","),
            originalLanguage = details.originalLanguage,
        )
    } else {
        insertNamed(
            UserMediaEntity(
                mediaId = showId,
                mediaType = mediaType,
                title = details.title,
                posterPath = details.posterPath,
                backdropPath = details.backdropPath,
                userRating = null,
                review = null,
                isLiked = false,
                isInWatchlist = false,
                isWatched = false,
                watchedAt = null,
                releaseDate = details.releaseDate,
                imdbRating = null,
                ratingSource = null,
                ratedAt = null,
                isAdult = false,
                genres = details.genres.map { it.id }.takeIf { it.isNotEmpty() }?.joinToString(","),
                originCountries = details.originCountries.takeIf { it.isNotEmpty() }?.joinToString(","),
                originalLanguage = details.originalLanguage,
                runtimeMinutes = details.runtime,
                createdAt = now,
                updatedAt = now,
                lang = TmdbLanguage.title,
            ),
        )
    }
    return true
}

/** The mapper's no-title fallback — a placeholder, never a show's name. */
private const val NO_TITLE_PLACEHOLDER = "—"

/**
 * True when the row cannot name its title yet: absent, blank, the no-title placeholder, or still
 * holding the raw web key («tv:1396») that an import writes before enrichment runs.
 */
internal fun UserMediaEntity?.needsName(): Boolean {
    if (this == null || title.isBlank() || title == NO_TITLE_PLACEHOLDER) return true
    return WEB_KEY.matches(title)
}
