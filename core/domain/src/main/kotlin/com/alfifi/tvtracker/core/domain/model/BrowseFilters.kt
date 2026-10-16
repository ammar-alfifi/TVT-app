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

/**
 * Browse presentation mode. `TRENDING` is the "رائج سعودي" feed: a popularity-ordered discover
 * query restricted to the titles streaming on Saudi platforms.
 */
enum class BrowseMode {
    DISCOVER,
    TRENDING,
}

/**
 * Sort options. [apiValue] is the TMDB fetch order; `POPULARITY` and `RATING` deliberately share
 * `popularity.desc` — the final ordering is then re-applied locally from the IMDb statistics
 * (vote count / score) once enrichment has run.
 */
enum class SortOption(val apiValue: String) {
    POPULARITY("popularity.desc"),
    RATING("popularity.desc"),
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
    /**
     * Minimum number of IMDb votes a browse row must carry to be shown. Applied to already-enriched
     * rows only: a row whose `imdbVotes` is still unknown stays visible until enrichment answers.
     */
    val minImdbVotes: Int = 50,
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
            // The enum name, not the API value: POPULARITY and RATING fetch the same order.
            append("|sort=").append(sort.name)
            append("|votes=").append(minImdbVotes)
            append("|prov=").append(providerIds.sorted().joinToString(","))
            append("|reg=").append(region)
            append("|lang=").append(language)
        }

    val hasActiveFilters: Boolean
        get() = includedGenres.isNotEmpty() ||
            excludedGenres != setOf(ANIMATION_GENRE_ID) ||
            year != null ||
            sort != SortOption.POPULARITY ||
            minImdbVotes != 50 ||
            providerIds.isNotEmpty()

    companion object {
        /** TMDB animation genre — excluded by default, exactly like the web app (P2-2). */
        const val ANIMATION_GENRE_ID = 16
    }
}
