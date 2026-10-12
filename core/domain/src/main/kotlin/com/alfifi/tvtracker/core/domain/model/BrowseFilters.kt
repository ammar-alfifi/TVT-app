package com.alfifi.tvtracker.core.domain.model

/** Distinguishes the two top-level content kinds across API paths and cache labels. */
enum class MediaKind(val raw: String) {
    MOVIE("movie"),
    SERIES("tv"),
    ;

    companion object {
        fun fromRaw(raw: String): MediaKind = entries.firstOrNull { it.raw == raw } ?: MOVIE
    }
}

/** Browse presentation mode; `TRENDING` maps to the trending feeds. */
enum class BrowseMode {
    DISCOVER,
    TRENDING,
}

/** TMDB discover sort options (series map their date sorts to `first_air_date.*`). */
enum class SortOption(val apiValue: String) {
    POPULARITY("popularity.desc"),
    RATING("vote_average.desc"),
    NEWEST("primary_release_date.desc"),
    OLDEST("primary_release_date.asc"),
}

/**
 * Immutable browse query. [label] is a stable, deterministic cache key used for both the Room
 * paging table and the remote-key cursor — this is the Android counterpart of the web's URL sync
 * (the filter state is encoded into the query identity rather than the address bar).
 */
data class BrowseFilters(
    val kind: MediaKind = MediaKind.MOVIE,
    val mode: BrowseMode = BrowseMode.DISCOVER,
    val includedGenres: Set<Int> = emptySet(),
    val excludedGenres: Set<Int> = setOf(ANIMATION_GENRE_ID),
    val year: Int? = null,
    val sort: SortOption = SortOption.POPULARITY,
    val minVotes: Int = 50,
    val providerIds: Set<Int> = emptySet(),
    val region: String = "SA",
    val language: String = "ar",
) {

    /** Deterministic label, safe for SQL keys and cache hashing. */
    val label: String
        get() = buildString {
            append("browse")
            append('|').append(kind.raw)
            append('|').append(if (mode == BrowseMode.TRENDING) "trend" else "discover")
            append("|inc=").append(includedGenres.sorted().joinToString(","))
            append("|exc=").append(excludedGenres.sorted().joinToString(","))
            append("|year=").append(year ?: 0)
            append("|sort=").append(sort.apiValue)
            append("|votes=").append(minVotes)
            append("|prov=").append(providerIds.sorted().joinToString(","))
            append("|reg=").append(region)
            append("|lang=").append(language)
        }

    val hasActiveFilters: Boolean
        get() = includedGenres.isNotEmpty() ||
            excludedGenres != setOf(ANIMATION_GENRE_ID) ||
            year != null ||
            sort != SortOption.POPULARITY ||
            minVotes != 50 ||
            providerIds.isNotEmpty()

    companion object {
        /** TMDB animation genre — excluded by default, exactly like the web app (P2-2). */
        const val ANIMATION_GENRE_ID = 16
    }
}
