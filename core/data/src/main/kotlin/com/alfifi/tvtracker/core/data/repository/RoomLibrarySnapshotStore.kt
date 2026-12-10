package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.domain.repository.LibrarySnapshotStore
import com.alfifi.tvtracker.core.domain.repository.StaleLibraryRow
import javax.inject.Inject
import javax.inject.Singleton

/** The Room side of the language pass: one query for stale rows, one statement per rewrite. */
@Singleton
class RoomLibrarySnapshotStore @Inject constructor(
    private val userMediaDao: UserMediaDao,
) : LibrarySnapshotStore {

    override suspend fun staleRows(language: String, limit: Int): List<StaleLibraryRow> =
        userMediaDao.staleForLanguage(language, limit).map { row ->
            StaleLibraryRow(
                mediaId = row.mediaId,
                mediaType = row.mediaType,
                title = row.title,
                posterPath = row.posterPath,
                lang = row.lang,
            )
        }

    override suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String?,
        runtimeMinutes: Int?,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) = userMediaDao.updateLocalized(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        backdropPath = backdropPath,
        language = language,
        releaseDate = releaseDate,
        runtimeMinutes = runtimeMinutes,
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    )
}
