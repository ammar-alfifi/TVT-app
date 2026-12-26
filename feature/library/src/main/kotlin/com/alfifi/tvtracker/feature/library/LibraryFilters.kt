package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.format.arabicCollator
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.isAnime

/**
 * The three lists "مكتبتي" pins at the top of its surface.
 *
 * A pinned list is a *view over the existing `user_media` flags and rating*, never a stored list
 * row: adding a title to «قائمة الانتظار» is the same write the details screen performs, so the
 * two screens can never disagree and no migration is needed.
 */
enum class PinnedListKind {
    WATCHLIST,
    WATCHED,
    RATED,
    LIKED,
    ;

    /** The name used by the navigation key; the enum itself never crosses a module boundary. */
    val key: String get() = name

    companion object {
        fun fromKey(key: String?): PinnedListKind? = entries.firstOrNull { it.name == key }
    }
}

/** The four category chips shared by the pinned library lists. */
enum class LibraryKindFilter {
    ALL,
    MOVIES,
    SERIES,
    ANIME,
    ;

    companion object {
        fun fromKey(key: String?): LibraryKindFilter? = entries.firstOrNull { it.name == key }
    }
}

/**
 * The sections of «تمت المشاهدة»: every title, films, series (non-anime), and the independent
 * Anime category (Japanese animation series only; anime films are ordinary films).
 */
enum class WatchedCategory(val key: String) {
    ALL("ALL"),
    FILMS("FILMS"),
    SERIES("SERIES"),
    ANIME("ANIME"),
    ;

    /** The category chip this section reports as selected. */
    val filter: LibraryKindFilter
        get() = when (this) {
            ALL -> LibraryKindFilter.ALL
            FILMS -> LibraryKindFilter.MOVIES
            SERIES -> LibraryKindFilter.SERIES
            ANIME -> LibraryKindFilter.ANIME
        }

    companion object {
        fun fromKey(key: String?): WatchedCategory? = entries.firstOrNull { it.name == key }

        /** The category a chip selects: «الكل» is every watched title. */
        fun of(filter: LibraryKindFilter): WatchedCategory = when (filter) {
            LibraryKindFilter.ALL -> ALL
            LibraryKindFilter.MOVIES -> FILMS
            LibraryKindFilter.SERIES -> SERIES
            LibraryKindFilter.ANIME -> ANIME
        }
    }
}

/**
 * The three categories of «تقييماتي».
 *
 * Each is a destination of its own instead of a tab: a film, a series and an episode are three
 * different records, and a reader arrives knowing which one they want. The hub lists the three
 * with their counts, and every category then has its own list, ordering and empty state.
 */
enum class RatedCategory {
    FILMS,
    SERIES,
    ANIME,
    EPISODES,
    ;

    /** The stable name that crosses the navigation boundary. */
    val key: String get() = name

    /** True for the category whose rows come from the `episodes` table. */
    val isEpisodes: Boolean get() = this == EPISODES

    /** Which `mediaType` this category keeps; null for episodes. */
    val mediaType: String?
        get() = when (this) {
            FILMS -> "movie"
            SERIES, ANIME -> "tv"
            EPISODES -> null
        }

    companion object {
        fun fromKey(key: String?): RatedCategory? = entries.firstOrNull { it.name == key }
    }
}

/**
 * Ordering of a pinned list, saved for the app (not for the list — a pinned list has no row).
 *
 * Purely presentational: it reorders the rows that are already in memory, so switching the order
 * never issues another query and never changes what the library holds.
 */
enum class PinnedSort {
    RECENT,
    TITLE,
    HIGHEST,
    LOWEST,
}

/**
 * The one date a pinned row shows — and the date [PinnedSort.RECENT] orders by.
 *
 * Exactly one date belongs to a pinned list: when the title joined the watchlist, when it was
 * watched, or when it was rated. «الأحدث» sorts by that date, so the dates printed on the rows
 * descend down the screen; it never sorts by [LibraryEntry.updatedAt], which is only when the row
 * was last touched (a backlog film logged today with an old watch date must not jump to the top).
 * Null when the list's own date was never recorded — sorting then falls back to the last touch.
 */
internal fun LibraryEntry.listDate(kind: PinnedListKind): Long? = when (kind) {
    PinnedListKind.WATCHLIST -> createdAt.takeIf { it > 0 }
    PinnedListKind.WATCHED -> watchedAt
    // Only the real rating stamp is shown: when the column was never written (a legacy or
    // imported row) the list prints no date rather than passing the last touch off as a rating
    // date. Ordering still falls back to [LibraryEntry.updatedAt] in the comparator below.
    PinnedListKind.RATED -> ratedAt
    PinnedListKind.LIKED -> updatedAt
}

/**
 * The comparator behind each [PinnedSort] on the pinned list [kind].
 *
 * Titles are compared with an Arabic collator instead of by code point, so letters that only differ
 * by a hamza (`أ` / `ا`) or a diacritic sort as one letter, the way a reader expects. Every order
 * falls back to the most recently touched row, which keeps equal-rated titles from jumping around.
 */
fun PinnedSort.comparator(kind: PinnedListKind): Comparator<LibraryEntry> = when (this) {
    PinnedSort.RECENT -> compareByDescending<LibraryEntry> { it.listDate(kind) ?: it.updatedAt }
        .thenByDescending { it.updatedAt }
    PinnedSort.TITLE -> titleComparator()
    PinnedSort.HIGHEST -> compareByDescending<LibraryEntry> { it.userRating ?: 0.0 }
        .thenByDescending { it.updatedAt }

    PinnedSort.LOWEST -> compareBy<LibraryEntry> { it.userRating ?: 0.0 }
        .thenByDescending { it.updatedAt }
}

/**
 * The ordering of the rated-episode rows, mirroring [PinnedSort.comparator] for titles.
 *
 * «الأحدث» dates a row by its score, falling back to the watched date for rows written before the
 * score carried a date. «الاسم» groups a show's episodes together rather than scattering them by
 * the episode title, which is what a reader scans for.
 */
fun PinnedSort.episodeComparator(): Comparator<RatedEpisode> = when (this) {
    PinnedSort.RECENT -> compareByDescending<RatedEpisode> { it.date ?: 0L }
        .thenBy { it.showTitle }
        .thenBy { it.season }
        .thenBy { it.episode }

    PinnedSort.TITLE -> episodeTitleComparator()

    PinnedSort.HIGHEST -> compareByDescending<RatedEpisode> { it.rating ?: 0.0 }
        .thenByDescending { it.date ?: 0L }

    PinnedSort.LOWEST -> compareBy<RatedEpisode> { it.rating ?: 0.0 }
        .thenByDescending { it.date ?: 0L }
}

private fun titleComparator(): Comparator<LibraryEntry> =
    Comparator { left, right -> arabicCollator.compare(left.title, right.title) }

private fun episodeTitleComparator(): Comparator<RatedEpisode> =
    Comparator { left, right ->
        val byShow = arabicCollator.compare(left.showTitle, right.showTitle)
        if (byShow != 0) return@Comparator byShow
        val bySeason = left.season.compareTo(right.season)
        if (bySeason != 0) return@Comparator bySeason
        left.episode.compareTo(right.episode)
    }

/** Applies the category filter shared by the pinned lists. */
fun List<LibraryEntry>.withCategory(filter: LibraryKindFilter): List<LibraryEntry> =
    when (filter) {
        LibraryKindFilter.ALL -> this
        LibraryKindFilter.MOVIES -> filter { it.mediaType == "movie" }
        LibraryKindFilter.SERIES -> filter { it.mediaType == "tv" && !it.isAnime() }
        LibraryKindFilter.ANIME -> filter { it.isAnime() }
    }
