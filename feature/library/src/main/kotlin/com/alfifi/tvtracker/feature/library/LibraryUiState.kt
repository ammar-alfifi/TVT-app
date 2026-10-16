package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaKind

/** Everything the library screen renders; every field streams straight from Room. */
data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.WATCHLIST,
    /** Active kind filter; null is "الكل" (the whole library). */
    val kind: MediaKind? = null,
    val ratingFilter: RatingFilter = RatingFilter.ALL,
    val ratingSort: RatingSort = RatingSort.RECENT,
    val stats: LibraryStats = LibraryStats(),
    val watchlist: List<LibraryEntry> = emptyList(),
    val watched: List<LibraryEntry> = emptyList(),
    val rated: List<LibraryEntry> = emptyList(),
    val lists: List<CustomList> = emptyList(),
    val loading: Boolean = true,
) {

    /** Rated entries with the tab's filter and sort applied. */
    val visibleRated: List<LibraryEntry>
        get() {
            val kindFilter = ratingFilter.kind
            val filtered = if (kindFilter == null) {
                rated
            } else {
                rated.filter { it.mediaType == kindFilter.raw }
            }
            return when (ratingSort) {
                RatingSort.RECENT -> filtered.sortedByDescending { it.updatedAt }
                RatingSort.HIGHEST -> filtered.sortedByDescending { it.userRating ?: 0.0 }
                RatingSort.LOWEST -> filtered.sortedBy { it.userRating ?: 0.0 }
            }
        }
}
