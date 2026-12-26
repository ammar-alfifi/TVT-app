package com.alfifi.tvtracker.core.domain.model

/**
 * The work identity TMDB and storage know: movies and series only. The independent Anime
 * category rides on series via [BrowseFilters.animeOnly] and never mints a third storage key.
 */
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
 * query restricted to the titles streaming on Saudi platforms. `UPCOMING` is the
 * date-windowed feed the explore screen drills down into ("الأكثر انتظاراً").
 */
enum class BrowseMode {
    DISCOVER,
    TRENDING,
    UPCOMING,

    /** «أشهر الأعمال» — the local IMDb universe ordered by vote count. */
    IMDB_VOTED,

    /** «الأعلى تقييماً» — the local IMDb universe ordered by its score. */
    IMDB_RATED,
    ;

    /** Stable cache-key fragment: the label of the browse query. */
    val cacheKey: String
        get() = when (this) {
            DISCOVER -> "discover"
            TRENDING -> "trend"
            UPCOMING -> "upcoming"
            IMDB_VOTED -> "imdb-voted"
            IMDB_RATED -> "imdb-rated"
        }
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
    /**
     * Manual genre exclusions. The shipped default is now empty: non-Japanese animation is
     * visible by default (ANIME_SUPPORT D2), and only anime itself is isolated — by
     * [animeOnly]'s opposite, the local `filterNot(isAnime)` every default surface applies.
     * A stored legacy `{16}` choice is still honoured as a manual full-animation exclusion.
     */
    val excludedGenres: Set<Int> = emptySet(),
    /**
     * The independent Anime category (Explore/Browse «أنمي»): only Japanese animation series pass.
     * Anime films are ordinary animation movies and stay in [MediaKind.MOVIE].
     */
    val animeOnly: Boolean = false,
    val year: Int? = null,
    val sort: SortOption = SortOption.POPULARITY,
    /**
     * Minimum number of IMDb votes a browse row must carry to be shown. Applied to already-enriched
     * rows only: a row whose `imdbVotes` is still unknown stays visible until enrichment answers.
     */
    val minImdbVotes: Int = DEFAULT_MIN_IMDB_VOTES,
    val providerIds: Set<Int> = emptySet(),
    val region: String = "SA",
    val language: String = "ar",
) {

    /**
     * Deterministic label, safe for SQL keys and cache hashing.
     *
     * Version policy (owner-decided): any change to this shape — a field added, removed or
     * reinterpreted — bumps the trailing `v` number in the same change, so a grid cached by
     * an older build is never served under a contract it was not fetched with.
     */
    val label: String
        get() = buildString {
            append("browse")
            append('|').append(kind.raw)
            append('|').append(mode.cacheKey)
            append("|inc=").append(includedGenres.sorted().joinToString(","))
            append("|exc=").append(excludedGenres.sorted().joinToString(","))
            append("|year=").append(year ?: 0)
            // The enum name, not the API value: POPULARITY and RATING fetch the same order.
            append("|sort=").append(sort.name)
            append("|votes=").append(minImdbVotes)
            append("|prov=").append(providerIds.sorted().joinToString(","))
            append("|reg=").append(region)
            append("|lang=").append(language)
            append("|anime=").append(if (animeOnly) 1 else 0)
            // v6: the anime category is series-only; Japanese animation films are ordinary
            // animation movies. Supersedes v5 so cached grids never mix the old definition.
            append("|v=").append(6)
        }

    val hasActiveFilters: Boolean
        get() = includedGenres.isNotEmpty() ||
            excludedGenres.isNotEmpty() ||
            animeOnly ||
            year != null ||
            sort != SortOption.POPULARITY ||
            minImdbVotes != DEFAULT_MIN_IMDB_VOTES ||
            providerIds.isNotEmpty()

    companion object {
        /** TMDB animation genre — the gate of the anime classification (ANIME_SUPPORT §2). */
        const val ANIMATION_GENRE_ID = AnimeClassification.ANIMATION_GENRE_ID

        /** The one vote floor every surface compares against. */
        const val DEFAULT_MIN_IMDB_VOTES = 50
    }
}
