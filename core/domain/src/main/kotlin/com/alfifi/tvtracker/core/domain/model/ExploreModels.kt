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

    /**
     * «أنمي — أفلام» (D7): standalone anime films inside the Anime tab. A presentation section
     * over `movie + isAnime`; details, tracking and sync stay on the ordinary movie path.
     */
    ANIME_FILMS,
}

/**
 * The sections of the default Movies/Series presentations, in feed order. The anime-only
 * type (ANIME_FILMS) is deliberately absent: enumerating `entries` here would append a
 * permanently-failed anime section to every default feed.
 */
val DEFAULT_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_VOTED,
    ExploreSectionType.TOP_RATED,
)

/**
 * The sections of the Anime presentation (D3), in feed order. The ordinary sections run
 * with the anime predicate applied over series only; films have their own dedicated section
 * (ANIME_FILMS) and never mix into a series row. This type never appears in a
 * Movies/Series feed.
 */
val ANIME_EXPLORE_SECTION_TYPES: List<ExploreSectionType> = listOf(
    ExploreSectionType.TRENDING,
    ExploreSectionType.ANTICIPATED,
    ExploreSectionType.TOP_RATED,
    ExploreSectionType.TOP_VOTED,
    ExploreSectionType.ANIME_FILMS,
)

/**
 * The browse query behind an explore section: the drill-down target of a section header.
 *
 * The feed shows a preview of every section; «عرض الكل» opens the full grid with exactly the
 * query of that section, so the two surfaces never disagree. Every anime section offers the
 * drill-down: the ranked previews are series-only (like every other anime section besides
 * ANIME_FILMS), so the single-kind browse grid reproduces them.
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

        // Anime films drill into the pure-anime movie scope (kind travels separately).
        ExploreSectionType.ANIME_FILMS -> ExploreSectionQuery(
            mode = BrowseMode.DISCOVER,
            sort = SortOption.POPULARITY,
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
