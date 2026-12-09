package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import javax.inject.Inject
import javax.inject.Singleton

/** A watched or plan-to-watch movie whose release date is known. */
data class MovieRelease(
    val id: Long,
    val title: String,
    val releaseDate: String,
    val posterPath: String?,
)

/** The local contract the movie-release notification needs; no network, no server. */
interface MovieReleaseSource {
    suspend fun watchlist(): List<MovieRelease>
}

@Singleton
class RoomMovieReleaseSource @Inject constructor(
    private val userMedia: UserMediaDao,
) : MovieReleaseSource {

    override suspend fun watchlist(): List<MovieRelease> =
        userMedia.watchedOrWatchlistMovieReleases().mapNotNull { row ->
            row.toRelease()
        }

    private fun UserMediaEntity.toRelease(): MovieRelease? {
        val date = releaseDate?.takeIf { it.isNotBlank() } ?: return null
        return MovieRelease(
            id = mediaId,
            title = title,
            releaseDate = date,
            posterPath = posterPath,
        )
    }
}
