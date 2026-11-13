package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import java.text.Collator
import java.util.Locale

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

/**
 * The three sections of «تمت المشاهدة».
 *
 * A film, a series and an episode are different records — counting them in one mixed list (the old
 * «الكل» chip) made the number and the list disagree. Each section is its own view, and the
 * episodes section reads the watched-episode rows the details screen writes.
 */
enum class WatchedCategory(val mediaType: String?) {
    /** Every watched title, films and series together — the list the shelf counts. */
    ALL(null),
    FILMS("movie"),
    SERIES("tv"),
    ;

    /** The same choice as the kind chip row, so the shelf reuses that control. */
    val kind: MediaKind?
        get() = when (this) {
            ALL -> null
            FILMS -> MediaKind.MOVIE
            SERIES -> MediaKind.SERIES
        }

    /** The stable name that crosses the navigation boundary. */
    val key: String get() = name

    companion object {
        fun fromKey(key: String?): WatchedCategory? = entries.firstOrNull { it.name == key }

        /** The category a kind chip selects: «الكل» is every watched title. */
        fun of(kind: MediaKind?): WatchedCategory = when (kind) {
            MediaKind.MOVIE -> FILMS
            MediaKind.SERIES -> SERIES
            null -> ALL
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
            SERIES -> "tv"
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
 * The comparator behind each [PinnedSort].
 *
 * Titles are compared with an Arabic collator instead of by code point, so letters that only differ
 * by a hamza (`أ` / `ا`) or a diacritic sort as one letter, the way a reader expects. Every order
 * falls back to the most recently touched row, which keeps equal-rated titles from jumping around.
 */
fun PinnedSort.comparator(): Comparator<LibraryEntry> = when (this) {
    PinnedSort.RECENT -> compareByDescending { it.updatedAt }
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

private fun titleComparator(): Comparator<LibraryEntry> {
    val collator = arabicCollator()
    return Comparator { left, right -> collator.compare(left.title, right.title) }
}

private fun episodeTitleComparator(): Comparator<RatedEpisode> {
    val collator = arabicCollator()
    return Comparator { left, right ->
        val byShow = collator.compare(left.showTitle, right.showTitle)
        if (byShow != 0) return@Comparator byShow
        val bySeason = left.season.compareTo(right.season)
        if (bySeason != 0) return@Comparator bySeason
        left.episode.compareTo(right.episode)
    }
}

private fun arabicCollator(): Collator = Collator.getInstance(Locale.forLanguageTag("ar")).apply {
    // Letters that differ only by a hamza or a diacritic sort as one letter, as a reader expects.
    strength = Collator.PRIMARY
}

/** Applies the kind filter shared by the pinned lists; `null` means «الكل». */
fun List<LibraryEntry>.withKind(kind: MediaKind?): List<LibraryEntry> =
    if (kind == null) this else filter { it.mediaType == kind.raw }
