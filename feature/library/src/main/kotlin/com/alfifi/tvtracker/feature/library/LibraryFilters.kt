package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.MediaKind

/** Top-level sections of "مكتبتي" (mirrors the web profile tabs). */
enum class LibraryTab {
    WATCHLIST,
    WATCHED,
    RATED,
    LISTS,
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
