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

    /** «الأكثر انتظاراً» — upcoming titles, ordered by popularity. */
    ANTICIPATED,

    /**
     * «أشهر الأعمال» — the most-voted titles of the IMDb universe, ordered by IMDb vote count.
     */
    TOP_VOTED,

    /** «الأعلى تقييماً» — the same universe ordered by its IMDb score. */
    TOP_RATED,
}

/**
 * The sections of the default Movies/Series/Anime categories, in feed order.
 */
val DEFAULT_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_VOTED,
    ExploreSectionType.TOP_RATED,
)

/**
 * The sections of the independent Anime category, in feed order. Every section runs with the
 * anime predicate applied over series only; anime films are ordinary animation movies and never
 * appear here.
 */
val ANIME_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_RATED,
    ExploreSectionType.TOP_VOTED,
)

/**
 * The browse query behind an explore section: the drill-down target of a section header.
 *
 * The feed shows a preview of every section; «عرض الكل» opens the full grid with exactly the
 * query of that section, so the two surfaces never disagree. Every anime section is series-only,
 * so the single-kind browse grid reproduces it exactly.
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
