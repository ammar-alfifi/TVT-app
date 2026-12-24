package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * A cached paging row for one browse query ([label] — see `BrowseFilters.label`).
 * The composite key keeps items of different queries and kinds apart; [orderIndex] preserves the
 * provider ordering so offline reads match the online feed exactly.
 */
@Entity(
    tableName = "browse_items",
    primaryKeys = ["label", "mediaType", "mediaId"],
    indices = [
        Index(value = ["label", "orderIndex"]),
        // The smart-list plan unions every feed then groups by (mediaType, mediaId). Without this
        // index that scan ends in a temporary B-tree and the join builds a throwaway index on every
        // query (measured: `SCAN browse_items` + `AUTOMATIC COVERING INDEX`), see د1.
        Index(value = ["mediaType", "mediaId"]),
    ],
)
data class BrowseItemEntity(
    val label: String,
    val orderIndex: Int,
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val overview: String?,
    val releaseDate: String?,
    /** IMDb rating snapshot (null until enriched) — see MODIFICATIONS §1. */
    val imdbRating: Double? = null,
    /** Number of IMDb votes behind [imdbRating] (null until enriched); drives the most-popular order. */
    val imdbVotes: Int? = null,
    /** "IMDB" when [imdbRating] answered, else null. */
    val ratingSource: String? = null,
    /** TMDB adult flag, filtered client-side from every list (MODIFICATIONS §5.3). */
    val isAdult: Boolean = false,
    /**
     * Comma-separated TMDB genre ids, exactly like `user_media.genres`.
     *
     * Null means "not known yet" — a roster row written before this column, or a feed answer without
     * genres. A work with unknown genres never matches a genre rule: silence beats a wrong match.
     */
    val genreIds: String? = null,
    /**
     * Raw origin countries, comma-separated (`JP,CN`), exactly like [genreIds]. Null means
     * unknown — classification is then `false`, never guessed (ANIME_SUPPORT §2). Stored raw so
     * so the one anime predicate classifies every row from the stored input with no re-enrichment.
     */
    val originCountries: String? = null,
    /** Raw TMDB original language (`ja`/`zh`/`ko`/…); null means unknown. */
    val originalLanguage: String? = null,
    val fetchedAt: Long,
)
