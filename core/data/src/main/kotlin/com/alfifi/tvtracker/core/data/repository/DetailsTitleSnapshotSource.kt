package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshot
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshotSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the title snapshot through the details repository, so refreshing the library also warms
 * the cache the details screen reads — the same request, not a second one.
 */
@Singleton
class DetailsTitleSnapshotSource @Inject constructor(
    private val detailsRepository: DetailsRepository,
) : TitleSnapshotSource {

    override suspend fun snapshot(mediaType: String, mediaId: Long): TitleSnapshot? {
        val details = detailsRepository.refreshDetails(mediaType, mediaId) ?: return null
        return TitleSnapshot(
            title = details.title,
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            runtimeMinutes = details.runtime,
            releaseDate = details.releaseDate,
            genreIds = details.genres.map { it.id },
            originCountries = details.originCountries,
            originalLanguage = details.originalLanguage,
        )
    }
}
