package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListsHubNode
import com.alfifi.tvtracker.core.domain.model.buildListsHub

/**
 * Everything the library hub renders; every field streams straight from Room.
 *
 * The hub is one surface now: the continue-watching rail, the three pinned lists (rendered from
 * the live counters) and the user's own lists. A pinned list's rows are read by its own screen
 * from the same repository, so this state never duplicates them.
 */
enum class LibraryAnnouncement {
    FolderCreated,
    FolderDeleted,
    ListDeleted,
    WriteFailed,
}

data class LibraryUiState(
    val stats: LibraryStats = LibraryStats(),
    /** In-progress series shown above the pinned lists; empty when nothing is being followed. */
    val continueWatching: List<ContinueWatchingShow> = emptyList(),
    /** The rail folded into its header; remembered across launches. */
    val continueWatchingCollapsed: Boolean = false,
    /**
     * Shows whose artwork fallback is spoiler-safe (last watched still only, never the show's
     * own backdrop or poster) — the resolved per-series protection for rail entries.
     */
    val spoilerProtectedIds: Set<Long> = emptySet(),
    val lists: List<CustomList> = emptyList(),
    val folders: List<ListFolder> = emptyList(),
    /**
     * True once the lists have been read at least once.
     *
     * The hub's lists come from a shared flow that stops five seconds after the screen closes, so
     * the first emission after coming back is not instant. Without this flag the empty state
     * («لا قوائم ولا مجلدات بعد») painted over seven existing lists until the flow woke up (F7).
     */
    val listsLoaded: Boolean = false,
    /** The list whose live share link is being shown, or null while the dialog is closed. */
    val shareListName: String? = null,
    /** The stable id the share token keys on, so renaming never breaks the link. */
    val shareListId: String? = null,
    /** The live link for [shareListName], once minted. */
    val shareLiveLink: String? = null,
    /** True while the link is being minted. */
    val sharePending: Boolean = false,
    /** True while the live link is being revoked. */
    val shareRevoking: Boolean = false,
    /** True after the link was revoked successfully. */
    val shareRevoked: Boolean = false,
    /** True when minting or revoking failed. */
    val shareFailed: Boolean = false,
    val loading: Boolean = true,
    /** A Room stream failed; the screen must offer a retry instead of pretending to be empty. */
    val loadError: Boolean = false,
    /** One-shot outcome of a hub write, announced by the screen only after Room accepted it. */
    val announcement: LibraryAnnouncement? = null,
) {

    /** The count a pinned list shows, straight from the same counters the header reads. */
    fun pinnedCount(kind: PinnedListKind): Int = when (kind) {
        PinnedListKind.WATCHLIST -> stats.watchlist
        PinnedListKind.WATCHED -> stats.watched
        // «تقييماتي» is one place for both halves, so its counter names both; the screen's
        // tabs then split them into «الأفلام والمسلسلات» and «الحلقات».
        PinnedListKind.RATED -> stats.rated + stats.ratedEpisodes
        PinnedListKind.LIKED -> stats.liked
    }

    /** True only when every stream is still empty — used to pick between a loader and real content. */
    val isEmptyLibrary: Boolean
        get() = stats == LibraryStats() && lists.isEmpty() && folders.isEmpty() &&
            continueWatching.isEmpty()

    /**
     * The lists hub as a tree. Folders nest to any depth (the web allowed it, so an imported
     * backup can contain it), and a list whose folder vanished is shown at the root rather than
     * disappearing.
     *
     * Built lazily once per state instance: recomposing a 100-item grid must not rebuild the tree
     * on every frame.
     */
    val hub: ListsHubNode by lazy(LazyThreadSafetyMode.NONE) { buildListsHub(folders, lists) }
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
