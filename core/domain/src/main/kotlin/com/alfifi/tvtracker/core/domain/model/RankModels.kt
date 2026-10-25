package com.alfifi.tvtracker.core.domain.model

/**
 * Which global ranking a browse feed asks the aggregated statistics store for. [apiValue] is the
 * `/api/db/v1/top` vocabulary: `votes` → most voted ("الأكثر رواجاً"), `rating` → best rated
 * ("الأعلى تقييماً").
 */
enum class RankBy(val apiValue: String) {
    VOTES("votes"),
    RATING("rating"),
}

/**
 * One row of the global ranking: an IMDb title id with its 1-based [rank] and the score behind it.
 * Entries are used exactly as the store nominated them — the client only links them to its screen
 * items through the local TMDB→IMDb bridge and orders by [rank].
 */
data class GlobalRankEntry(
    val imdbId: String,
    val rank: Int,
    val rating: Double? = null,
    val votes: Int? = null,
    /** The TMDB id of the same title — the bridge key and the details-screen id. */
    val tmdbId: Long? = null,
    /** `movie` or `tv` — the ranking covers both kinds. */
    val kind: String? = null,
    /** The localized title, as the bundled seed carries it. */
    val title: String? = null,
    /** The TMDB poster path (`/xyz.jpg`) of the title. */
    val posterPath: String? = null,
    /** The release year. */
    val year: Int? = null,
)

/**
 * The global ranking a sort consults: popularity orders by vote count, rating by score, and the
 * date-based sorts (الأحدث/الأقدم) stay pure TMDB navigation with the provider's own order.
 */
val SortOption.rankBy: RankBy?
    get() = when (this) {
        SortOption.POPULARITY -> RankBy.VOTES
        SortOption.RATING -> RankBy.RATING
        SortOption.NEWEST, SortOption.OLDEST -> null
    }
