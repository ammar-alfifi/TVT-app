package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import kotlinx.serialization.Serializable

/** A user-owned tracking/rating row for a single media item. */
@Entity(
    tableName = "user_media",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [
        Index("updatedAt"),
        Index("isInWatchlist"),
        // 31 → 32: the profile's counters and the library's "rated"/"liked" shelves filter on these
        // three; without them each read walked every row the user owns (`SCAN user_media`).
        Index("isWatched"),
        Index("isLiked"),
        Index("userRating"),
    ],
)
@Serializable
data class UserMediaEntity(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val userRating: Double?,
    val review: String?,
    val isLiked: Boolean,
    val isInWatchlist: Boolean,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
    /** Release date snapshot (`yyyy-MM-dd`), kept so the "classic movies" badge is offline-safe. */
    val releaseDate: String? = null,
    /** IMDb rating snapshot for library cards (null until enriched) — see MODIFICATIONS §1. */
    val imdbRating: Double? = null,
    /** "IMDB" when [imdbRating] answered, else null. */
    val ratingSource: String? = null,
    /** Date the rating was last changed (`userRating`), powering the profile summaries. */
    val ratedAt: Long? = null,
    /** TMDB adult flag, filtered client-side while the option is on (MODIFICATIONS §5.3). */
    val isAdult: Boolean = false,
    /** Comma-separated TMDB genre ids, powering the profile taste map (MODIFICATIONS §6). */
    val genres: String? = null,
    /** Runtime snapshot in minutes, powering the watch-hours estimate. */
    val runtimeMinutes: Int? = null,
    /**
     * Raw origin countries, comma-separated (`JP,CN`) — the anime classification input, stored
     * raw so the effective predicate follows the current «include donghua» setting (D1/D6).
     */
    val originCountries: String? = null,
    /** Raw TMDB original language (`ja`/`zh`/`ko`/…); null means unknown. */
    val originalLanguage: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /**
     * The TMDB title language [title]/[posterPath] were captured in. `NULL` means "unknown" (an
     * import, or a row written before this column existed) and is refreshed next time the language
     * pass runs — see `LocalizationRefresher`.
     */
    val lang: String? = null,
)
