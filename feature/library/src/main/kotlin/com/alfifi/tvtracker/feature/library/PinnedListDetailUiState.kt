package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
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
    val kindFilter: LibraryKindFilter = LibraryKindFilter.ALL,
    val sort: PinnedSort = PinnedSort.RECENT,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    /**
     * Which category of «تقييماتي» is open. Null while the hub lists the three categories;
     * ignored by the other pinned lists.
     */
    val ratedCategory: RatedCategory? = null,
    /** Every episode the user scored; only the ratings screen reads it. */
    val episodes: List<RatedEpisode> = emptyList(),
    /** Which section of «تمت المشاهدة» is open; ignored by the other pinned lists. */
    val watchedCategory: WatchedCategory = WatchedCategory.ALL,
    /** The episode stream has not answered yet (separate from the titles' [loading]). */
    val episodesLoading: Boolean = true,
    /** The title row whose rating/like/review sheet is open. */
    val ratingTarget: LibraryEntry? = null,
    /** The episode row whose rating sheet is open. */
    val ratingTargetEpisode: RatedEpisode? = null,
    /** The title row waiting for the removal confirmation. */
    val pendingRemoval: LibraryEntry? = null,
    /** The episode row waiting for the removal confirmation. */
    val pendingRemovalEpisode: RatedEpisode? = null,
    val feedback: PinnedListFeedback? = null,
) {

    /** True only on the ratings screen, where the three categories live. */
    val isRated: Boolean get() = kind == PinnedListKind.RATED

    /** True only on «تمت المشاهدة», whose sections are films, series and episodes. */
    val isWatched: Boolean get() = kind == PinnedListKind.WATCHED

    /** True while the screen is the ratings hub rather than one of its category lists. */
    val isRatedHub: Boolean get() = isRated && ratedCategory == null

    /** Ratings of films — every movie, including Japanese animation films (animation). */
    val ratedFilmCount: Int by lazy(LazyThreadSafetyMode.NONE) {
        entries.withCategory(LibraryKindFilter.MOVIES).size
    }

    /** Ratings of series — non-anime series only. */
    val ratedSeriesCount: Int by lazy(LazyThreadSafetyMode.NONE) {
        entries.withCategory(LibraryKindFilter.SERIES).size
    }

    /** Ratings of anime — Japanese animation series only. */
    val ratedAnimeCount: Int by lazy(LazyThreadSafetyMode.NONE) {
        entries.withCategory(LibraryKindFilter.ANIME).size
    }

    /** Ratings of episodes. */
    val ratedEpisodeCount: Int get() = episodes.size

    /** Every rating in the hub: films, series, anime and episodes. */
    val ratedTotal: Int get() = ratedFilmCount + ratedSeriesCount + ratedAnimeCount + ratedEpisodeCount

    /**
     * The rows after the active category, kind filter and order; filtered in memory, never stored.
     *
     * A category screen ignores [kindFilter] (its media kind is already fixed) and the episodes
     * category has no title rows at all, so its list stays empty here and reads [visibleEpisodes].
     */
    val visible: List<LibraryEntry> by lazy(LazyThreadSafetyMode.NONE) {
        val base = when {
            isRated && ratedCategory == RatedCategory.FILMS ->
                entries.withCategory(LibraryKindFilter.MOVIES)
            isRated && ratedCategory == RatedCategory.SERIES ->
                entries.withCategory(LibraryKindFilter.SERIES)
            isRated && ratedCategory == RatedCategory.ANIME ->
                entries.withCategory(LibraryKindFilter.ANIME)
            isRated && ratedCategory == RatedCategory.EPISODES -> emptyList()
            isWatched && watchedCategory == WatchedCategory.FILMS ->
                entries.withCategory(LibraryKindFilter.MOVIES)
            isWatched && watchedCategory == WatchedCategory.SERIES ->
                entries.withCategory(LibraryKindFilter.SERIES)
            isWatched && watchedCategory == WatchedCategory.ANIME ->
                entries.withCategory(LibraryKindFilter.ANIME)
            else -> entries.withCategory(kindFilter)
        }
        base.sortedWith(sort.comparator(kind))
    }

    /** The same rows as the rich list renderer wants them. */
    val rows: List<ListItem> by lazy(LazyThreadSafetyMode.NONE) {
        visible.mapIndexed { index, entry -> entry.toRow(index, kind) }
    }

    /**
     * The episode rows after the same ordering the titles use.
     */
    val visibleEpisodes: List<RatedEpisode> by lazy(LazyThreadSafetyMode.NONE) {
        episodes.sortedWith(sort.episodeComparator())
    }

    /**
     * True when the list is not empty but the filter hides everything.
     *
     * «تمت المشاهدة» has no mixed state to fall back to — its sections are exclusive, so an empty
     * section is an empty section, not a filter the user can clear.
     */
    val filteredEmpty: Boolean get() = !isWatched && entries.isNotEmpty() && visible.isEmpty()
}

/** One snackbar message after a removal or a failed personal write. */
sealed interface PinnedListFeedback {
    data class Removed(val title: String) : PinnedListFeedback

    /** An episode's score was cleared; the episode itself and its review stay. */
    data object EpisodeRemoved : PinnedListFeedback

    /** A personal write failed; the row keeps the values it had before the failed attempt. */
    data object WriteFailed : PinnedListFeedback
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
    // Exactly one date travels per list, and it is the date that list is about — the same
    // [listDate] «الأحدث» sorts by, so nothing is guessed at render time and the printed dates
    // always descend under that order.
    addedAt = if (kind == PinnedListKind.WATCHLIST) listDate(kind) ?: 0 else 0,
    isLiked = isLiked,
    review = review,
    watchedDate = listDate(kind).takeIf { kind == PinnedListKind.WATCHED },
    ratedAt = listDate(kind).takeIf { kind == PinnedListKind.RATED },
    meta = ListMeta(rating = imdbRating, stillPath = backdropPath),
)
