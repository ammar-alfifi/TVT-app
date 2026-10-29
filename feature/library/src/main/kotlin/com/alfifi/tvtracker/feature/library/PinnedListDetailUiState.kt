package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode

/**
 * State of one pinned list: its rows, how they are drawn and the pending personal edit.
 *
 * The rows are the same `user_media` projection the details screen writes, mapped onto the rich
 * list-row model, so the pinned lists reuse the custom lists' renderer instead of the old poster
 * grid. Nothing here is stored: removing a row clears the flag/rating behind it.
 */
data class PinnedListDetailUiState(
    val kind: PinnedListKind = PinnedListKind.WATCHLIST,
    val entries: List<LibraryEntry> = emptyList(),
    val viewMode: PinnedListViewMode = PinnedListViewMode.ROWS,
    val kindFilter: MediaKind? = null,
    val sort: PinnedSort = PinnedSort.RECENT,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    /** The row whose rating/like/review sheet is open. */
    val ratingTarget: LibraryEntry? = null,
    /** The row waiting for the removal confirmation. */
    val pendingRemoval: LibraryEntry? = null,
    val feedback: PinnedListFeedback? = null,
) {

    /** The rows after the kind filter and the active order; filtered in memory, never stored. */
    val visible: List<LibraryEntry> by lazy(LazyThreadSafetyMode.NONE) {
        entries.withKind(kindFilter).sortedWith(sort.comparator())
    }

    /** The same rows as the rich list renderer wants them. */
    val rows: List<ListItem> by lazy(LazyThreadSafetyMode.NONE) {
        visible.mapIndexed { index, entry -> entry.toRow(index, kind) }
    }

    /** True when the list is not empty but the filter hides everything. */
    val filteredEmpty: Boolean get() = entries.isNotEmpty() && visible.isEmpty()
}

/** One message for the snackbar after a removal. */
sealed interface PinnedListFeedback {
    data class Removed(val title: String) : PinnedListFeedback
}

/**
 * Maps a tracked title onto the rich row model.
 *
 * Only the media-level state travels: the personal rating, the like, the review, the IMDb snapshot
 * and the one date the list is about. A pinned list never carries per-list values — it is a view of
 * the user's one row.
 */
internal fun LibraryEntry.toRow(position: Int, kind: PinnedListKind): ListItem = ListItem(
    itemKey = key,
    itemType = if (isSeries) ListItemType.TV else ListItemType.MOVIE,
    title = title,
    subtitle = null,
    workTitle = null,
    imagePath = posterPath,
    imageKind = ListImageKind.POSTER,
    personalRating = userRating,
    customImagePath = null,
    position = position,
    // Exactly one date travels per list, and it is the date that list is about: when it joined
    // the watchlist, when it was watched, or when it was rated. Nothing is guessed at render time.
    addedAt = createdAt.takeIf { it > 0 && kind == PinnedListKind.WATCHLIST } ?: 0,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedAt.takeIf { kind == PinnedListKind.WATCHED },
    ratedAt = (ratedAt ?: updatedAt).takeIf { kind == PinnedListKind.RATED },
    meta = ListMeta(rating = imdbRating, stillPath = backdropPath),
)
