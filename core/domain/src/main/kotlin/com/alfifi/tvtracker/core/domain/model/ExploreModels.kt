package com.alfifi.tvtracker.core.domain.model

/**
 * Sections of the explore feed.
 *
 * The set mirrors the «Discover» screen of the Trakt Android app (`tv.trakt.trakt` 3.24.1) as
 * observed with REA on the shipped APK and confirmed against the open-source repository: a
 * vertically stacked feed of horizontal poster rows — one row per section — where every row can be
 * collapsed and opens a full list of its items.
 */
enum class ExploreSectionType {
    /** «الرائج» — what people are watching right now (TMDB weekly activity trend). */
    TRENDING,

    /** «أحدث الإصدارات» — titles released inside the recent window. */
    NEW_RELEASES,

    /** «الأكثر انتظاراً» — upcoming titles, ordered by popularity. */
    ANTICIPATED,

    /**
     * «أشهر الأعمال» — the most-voted titles of the IMDb universe, ordered by IMDb vote count.
     */
    TOP_VOTED,

    /** «الأعلى تقييماً» — the same universe ordered by its IMDb score. */
    TOP_RATED,

    /**
     * «أنمي — أفلام» (D7): standalone anime films inside the Anime tab. A presentation section
     * over `movie + isAnime`; details, tracking and sync stay on the ordinary movie path.
     */
    ANIME_FILMS,

    /**
     * «أنمي هذا الربع»: the honest approximation of seasonal anime allowed by TMDB — a
     * current-quarter first-air-date window ordered by popularity. It is named for the quarter
     * it actually is, never for true broadcast seasonality (that arrives with Card 10).
     */
    SEASONAL_ANIME,
}

/**
 * The sections of the default Movies/Series presentations, in feed order. The anime-only
 * types (ANIME_FILMS, SEASONAL_ANIME) are deliberately absent: enumerating `entries` here
 * would append two permanently-failed anime sections to every default feed.
 */
val DEFAULT_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.NEW_RELEASES,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_VOTED,
    ExploreSectionType.TOP_RATED,
)

/**
 * The sections of the Anime presentation (D3), in feed order. The five ordinary sections run
 * with the anime predicate applied, plus the seasonal approximation and the films section.
 * These types never appear in a Movies/Series feed.
 */
val ANIME_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.NEW_RELEASES,
    ExploreSectionType.SEASONAL_ANIME,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_RATED,
    ExploreSectionType.TOP_VOTED,
    ExploreSectionType.ANIME_FILMS,
)

/**
 * The browse query behind an explore section: the drill-down target of a section header.
 *
 * The feed shows a preview of every section; «عرض الكل» opens the full grid with exactly the
 * query of that section, so the two surfaces never disagree. One deliberate exception: the
 * anime segment's ranked previews merge both kinds into one chart (a film can top them),
 * and the single-kind browse grid cannot reproduce that — those two sections therefore
 * offer no drill-down in the anime segment at all instead of a disagreeing one.
 */
data class ExploreSectionQuery(
    val mode: BrowseMode,
    val sort: SortOption,
)

/** The browse query that matches this section. */
val ExploreSectionType.browseQuery: ExploreSectionQuery
    get() = when (this) {
        ExploreSectionType.TRENDING -> ExploreSectionQuery(
            mode = BrowseMode.TRENDING,
            sort = SortOption.POPULARITY,
        )

        ExploreSectionType.NEW_RELEASES -> ExploreSectionQuery(
            mode = BrowseMode.RECENT,
            sort = SortOption.NEWEST,
        )

        ExploreSectionType.ANTICIPATED -> ExploreSectionQuery(
            mode = BrowseMode.UPCOMING,
            sort = SortOption.POPULARITY,
        )

        ExploreSectionType.TOP_VOTED -> ExploreSectionQuery(
            mode = BrowseMode.IMDB_VOTED,
            sort = SortOption.POPULARITY,
        )

        ExploreSectionType.TOP_RATED -> ExploreSectionQuery(
            mode = BrowseMode.IMDB_RATED,
            sort = SortOption.RATING,
        )

        // Anime films drill into the pure-anime movie scope (kind travels separately).
        ExploreSectionType.ANIME_FILMS -> ExploreSectionQuery(
            mode = BrowseMode.DISCOVER,
            sort = SortOption.POPULARITY,
        )

        // The quarter window's grid counterpart is the recent-window feed, same scope.
        ExploreSectionType.SEASONAL_ANIME -> ExploreSectionQuery(
            mode = BrowseMode.RECENT,
            sort = SortOption.NEWEST,
        )
    }

/** One row of the explore feed: a section label and the titles under it. */
data class ExploreSection(
    val type: ExploreSectionType,
    val items: List<MediaSummary>,
)

/**
 * The two sections whose content *is* an ordering.
 *
 * Their first card has to be the list's first title: de-duplicating them against the sections above
 * erased 8 of the IMDb chart's first 14 films (including #1, #2 and #3) and left the row starting at
 * #4, which reads as a random selection rather than a ranking.
 */
val ExploreSectionType.isRanked: Boolean
    get() = this == ExploreSectionType.TOP_VOTED || this == ExploreSectionType.TOP_RATED
