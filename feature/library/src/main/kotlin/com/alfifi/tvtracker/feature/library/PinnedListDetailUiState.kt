package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.MediaKind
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
    val kindFilter: MediaKind? = null,
    /** «أنمي فقط»: effective anime over each entry's stored raw origin (Card 7), offline. */
    val animeOnly: Boolean = false,
    /** The local «include donghua» setting the anime filter reads (D1). */
    val includeDonghuaInAnime: Boolean = false,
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

    /** Ratings of films — the hub's first category. */
    val ratedFilmCount: Int by lazy(LazyThreadSafetyMode.NONE) {
        entries.count { it.mediaType == RatedCategory.FILMS.mediaType }
    }

    /** Ratings of series — the hub's second category. */
    val ratedSeriesCount: Int by lazy(LazyThreadSafetyMode.NONE) {
        entries.count { it.mediaType == RatedCategory.SERIES.mediaType }
    }

    /** Ratings of episodes — the hub's third category. */
    val ratedEpisodeCount: Int get() = episodes.size

    /** Every rating in the hub, titles and episodes together. */
    val ratedTotal: Int get() = ratedFilmCount + ratedSeriesCount + ratedEpisodeCount

    /**
     * The rows after the active category, kind filter and order; filtered in memory, never stored.
     *
     * A category screen ignores [kindFilter] (its media kind is already fixed) and the episodes
     * category has no title rows at all, so its list stays empty here and reads [visibleEpisodes].
     */
    val visible: List<LibraryEntry> by lazy(LazyThreadSafetyMode.NONE) {
        val base = when {
            isRated && ratedCategory == RatedCategory.FILMS -> entries.withKind(MediaKind.MOVIE)
            isRated && ratedCategory == RatedCategory.SERIES -> entries.withKind(MediaKind.SERIES)
            isRated && ratedCategory == RatedCategory.EPISODES -> emptyList()
            isWatched && watchedCategory == WatchedCategory.FILMS -> entries.withKind(MediaKind.MOVIE)
            isWatched && watchedCategory == WatchedCategory.SERIES ->
                entries.withKind(MediaKind.SERIES)
            else -> entries.withKind(kindFilter)
        }
        val scoped = if (animeOnly) {
            base.filter { entry ->
                com.alfifi.tvtracker.core.domain.model.AnimeClassification.isAnime(
                    genreIds = entry.genreIds,
                    originCountries = entry.originCountries,
                    originalLanguage = entry.originalLanguage,
                    includeDonghua = includeDonghuaInAnime,
                )
            }
        } else {
            base
        }
        scoped.sortedWith(sort.comparator(kind))
    }

    /** The same rows as the rich list renderer wants them. */
    val rows: List<ListItem> by lazy(LazyThreadSafetyMode.NONE) {
        visible.mapIndexed { index, entry -> entry.toRow(index, kind) }
    }

    /**
     * The episode rows after the same ordering the titles use. The anime filter reads the
     * show's stored origin on each episode row (unknown origin never matches, like works).
     */
    val visibleEpisodes: List<RatedEpisode> by lazy(LazyThreadSafetyMode.NONE) {
        val scoped = if (animeOnly) {
            episodes.filter { episode ->
                com.alfifi.tvtracker.core.domain.model.AnimeClassification.isAnime(
                    genreIds = episode.showGenreIds,
                    originCountries = episode.showOriginCountries,
                    originalLanguage = episode.showOriginalLanguage,
                    includeDonghua = includeDonghuaInAnime,
                )
            }
        } else {
            episodes
        }
        scoped.sortedWith(sort.episodeComparator())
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
