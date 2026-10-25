package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import java.text.Collator
import java.util.Locale

/** Top-level sections of "مكتبتي" (mirrors the web profile tabs). */
enum class LibraryTab {
    WATCHLIST,
    WATCHED,
    RATED,
    LOG,
    LISTS,
}

/** Kind filter of the watch log; a whole series and one of its episodes are different entries. */
enum class WatchLogFilter {
    ALL,
    MOVIES,
    SERIES,
    EPISODES,
}

/** Kind filter of the rated tab; the watchlist/watched tabs use a segmented control instead. */
enum class RatingFilter(val kind: MediaKind?) {
    ALL(null),
    MOVIE(MediaKind.MOVIE),
    SERIES(MediaKind.SERIES),
}

/** Ordering of the rated tab. */
enum class RatingSort {
    RECENT,
    HIGHEST,
    LOWEST,
}

/**
 * Ordering of the watchlist and watched grids.
 *
 * Purely presentational: it reorders the rows that are already in memory, so switching the order
 * never issues another query and never changes what the library holds.
 */
enum class MediaSort {
    RECENT,
    TITLE,
    RATING,
}

/**
 * The comparator behind each [MediaSort].
 *
 * Titles are compared with an Arabic collator instead of by code point, so letters that only differ
 * by a hamza (`أ` / `ا`) or a diacritic sort as one letter, the way a reader expects. Every order
 * falls back to the most recently touched row, which keeps equal-rated titles from jumping around.
 */
fun MediaSort.comparator(): Comparator<LibraryEntry> = when (this) {
    MediaSort.RECENT -> compareByDescending { it.updatedAt }
    MediaSort.TITLE -> titleComparator()
    MediaSort.RATING -> compareByDescending<LibraryEntry> { it.userRating ?: 0.0 }
        .thenByDescending { it.updatedAt }
}

private fun titleComparator(): Comparator<LibraryEntry> {
    val collator = Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        strength = Collator.PRIMARY
    }
    return Comparator { left, right -> collator.compare(left.title, right.title) }
}
