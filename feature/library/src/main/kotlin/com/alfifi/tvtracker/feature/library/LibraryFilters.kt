package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import java.text.Collator
import java.util.Locale

/**
 * The three lists "مكتبتي" pins at the top of its surface.
 *
 * A pinned list is a *view over the existing `user_media` flags and rating*, never a stored list
 * row: adding a title to «قائمة المشاهدة» is the same write the details screen performs, so the
 * two screens can never disagree and no migration is needed.
 */
enum class PinnedListKind {
    WATCHLIST,
    WATCHED,
    RATED,
    ;

    /** The name used by the navigation key; the enum itself never crosses a module boundary. */
    val key: String get() = name

    companion object {
        fun fromKey(key: String?): PinnedListKind? = entries.firstOrNull { it.name == key }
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

private fun titleComparator(): Comparator<LibraryEntry> {
    val collator = Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        strength = Collator.PRIMARY
    }
    return Comparator { left, right -> collator.compare(left.title, right.title) }
}

/** Applies the kind filter shared by the pinned lists; `null` means «الكل». */
fun List<LibraryEntry>.withKind(kind: MediaKind?): List<LibraryEntry> =
    if (kind == null) this else filter { it.mediaType == kind.raw }
