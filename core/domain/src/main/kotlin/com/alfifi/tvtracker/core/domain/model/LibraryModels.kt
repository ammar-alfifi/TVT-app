package com.alfifi.tvtracker.core.domain.model

/**
 * A title the user tracks, projected from a `user_media` row. Used by every library tab, so it
 * carries the whole personal state (rating/liked/watched/watchlist) plus the date the user last
 * touched it — enough to render cards without another round-trip to TMDB.
 */
data class LibraryEntry(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val userRating: Double?,
    val review: String?,
    val isLiked: Boolean,
    val isInWatchlist: Boolean,
    val isWatched: Boolean,
    val watchedAt: Long?,
    val updatedAt: Long,
) {

    val isSeries: Boolean get() = mediaType == "tv"

    /** Stable key for LazyList items and custom-list membership. */
    val key: String get() = libraryKey(mediaType, mediaId)

    /** Detached snapshot for the details screen and custom-list rows. */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        voteAverage = null,
        releaseDate = null,
    )
}

/** One row of a custom list, ordered by its stored `position`. */
data class LibraryItem(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val position: Int,
) {

    val key: String get() = libraryKey(mediaType, mediaId)

    /** Detached snapshot so list rows can open the details screen. */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        voteAverage = null,
        releaseDate = null,
    )
}

/** A user-built list with its cheap item count, as shown in the lists grid. */
data class CustomList(
    val id: Long,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val itemCount: Int,
    val createdAt: Long,
    val sortOrder: Int,
)

/** A watched/rated episode, projected from an `episodes` row for the history log. */
data class WatchedEpisode(
    val episodeId: Long,
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val title: String?,
    val watchedAt: Long?,
    val userRating: Double?,
)

/** Live counters for the library header, recomputed from Room on every write. */
data class LibraryStats(
    val rated: Int = 0,
    val watched: Int = 0,
    val watchlist: Int = 0,
    val liked: Int = 0,
    val watchedEpisodes: Int = 0,
    val completedSeasons: Int = 0,
)

/** Snapshot handed to the export dialog: the list plus its ordered items. */
data class CustomListExport(
    val listName: String,
    val description: String?,
    val items: List<LibraryItem>,
    val exportedAt: Long,
)

/** Shared key format so Room rows and UI state agree on identity. */
fun libraryKey(mediaType: String, mediaId: Long): String = "$mediaType:$mediaId"

/** Splits a [libraryKey] back into `mediaType to mediaId`. */
fun parseLibraryKey(key: String): Pair<String, Long>? {
    val separator = key.indexOf(':')
    val mediaId = if (separator > 0) key.substring(separator + 1).toLongOrNull() else null
    return mediaId?.let { key.substring(0, separator) to it }
}
