package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListsHubNode
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.buildListsHub

/** Everything the library screen renders; every field streams straight from Room. */
data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.WATCHLIST,
    /** Active kind filter; null is "الكل" (the whole library). */
    val kind: MediaKind? = null,
    val ratingFilter: RatingFilter = RatingFilter.ALL,
    val ratingSort: RatingSort = RatingSort.RECENT,
    /** Ordering shared by the watchlist and watched grids. */
    val sort: MediaSort = MediaSort.RECENT,
    val stats: LibraryStats = LibraryStats(),
    val watchlist: List<LibraryEntry> = emptyList(),
    val watched: List<LibraryEntry> = emptyList(),
    val rated: List<LibraryEntry> = emptyList(),
    /** Every dated viewing (titles and episodes), newest first. */
    val watchLog: List<WatchLogEntry> = emptyList(),
    val logFilter: WatchLogFilter = WatchLogFilter.ALL,
    /** In-progress series shown above the tabs; empty when nothing is being followed. */
    val continueWatching: List<ContinueWatchingShow> = emptyList(),
    /** The rail folded into its header; remembered across launches. */
    val continueWatchingCollapsed: Boolean = false,
    val lists: List<CustomList> = emptyList(),
    val folders: List<ListFolder> = emptyList(),
    /** A complete `backup.json` body waiting to be shared, or null. */
    val webBackup: String? = null,
    val webBackupEmpty: Boolean = false,
    /** The backup could not be prepared at all (as opposed to "there is nothing to export"). */
    val webBackupFailed: Boolean = false,
    val loading: Boolean = true,
    /** A Room stream failed; the screen must offer a retry instead of pretending to be empty. */
    val loadError: Boolean = false,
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

    /** True when the visible grid is empty only because a filter excluded everything. */
    val filteredRatedEmpty: Boolean get() = rated.isNotEmpty() && visibleRated.isEmpty()

    /** The log narrowed to one kind of viewing. */
    val visibleWatchLog: List<WatchLogEntry>
        get() = when (logFilter) {
            WatchLogFilter.ALL -> watchLog
            WatchLogFilter.MOVIES -> watchLog.filter { it.isMovie }
            WatchLogFilter.SERIES -> watchLog.filter { it.isSeries }
            WatchLogFilter.EPISODES -> watchLog.filter { it.isEpisode }
        }

    /**
     * The lists hub as a tree. Folders nest to any depth (the web allowed it, so an imported
     * backup can contain it), and a list whose folder vanished is shown at the root rather than
     * disappearing.
     *
     * Built lazily once per state instance: recomposing a 100-item grid must not rebuild the tree
     * on every frame.
     */
    val hub: ListsHubNode by lazy(LazyThreadSafetyMode.NONE) { buildListsHub(folders, lists) }

    /** Every folder, flat and indented-ready, for the "move to folder" picker. */
    val flatFolders: List<Pair<ListFolder, Int>> by lazy(LazyThreadSafetyMode.NONE) { flatten(hub) }

    private fun flatten(node: ListsHubNode, depth: Int = 0): List<Pair<ListFolder, Int>> =
        node.childFolders.flatMap { child ->
            val folder = child.folder
            if (folder == null) emptyList() else listOf(folder to depth) + flatten(child, depth + 1)
        }
}

/**
 * True when the user hid this show from the rail and has not watched another episode since.
 * The dismissal stores the episode count at tap time, so a newer viewing raises the count and the
 * show returns on its own.
 */
internal fun ContinueWatchingShow.isDismissedFromRail(dismissed: Map<Long, Int>): Boolean {
    val hiddenAt = dismissed[mediaId] ?: return false
    return watchedEpisodes <= hiddenAt
}
