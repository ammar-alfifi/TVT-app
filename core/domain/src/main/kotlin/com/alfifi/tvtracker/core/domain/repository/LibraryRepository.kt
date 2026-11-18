package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import kotlinx.coroutines.flow.Flow

/**
 * Read/write surface of "مكتبتي": the watchlist, ratings, the custom lists and the live counters.
 *
 * Every stream is a plain Room `Flow`, so any write from the details screen (or another device once
 * Telegram sync lands) is reflected immediately without a manual refresh.
 */
@Suppress("TooManyFunctions") // cohesive library contract: 4 read streams + list CRUD + ordering.
interface LibraryRepository {

    /** Watchlist rows, optionally narrowed to one media type (`movie`/`tv`). */
    fun observeWatchlist(mediaType: String? = null): Flow<List<LibraryEntry>>

    /** Titles the user marked as watched, optionally narrowed to one media type. */
    fun observeWatched(mediaType: String? = null): Flow<List<LibraryEntry>>

    /** Every rated title, newest first. */
    fun observeRated(): Flow<List<LibraryEntry>>

    /** The works the user liked (the profile's «أعجبني» rail opens this list). */
    fun observeLiked(): Flow<List<LibraryEntry>>

    /**
     * Every personal row as a plain Room projection, without the IMDb enrichment pass.
     *
     * Profile rails read the same rows in four shapes (liked, rated, reviewed, watchlist) and must
     * paint before the network answers, so they share this single unenriched stream instead of
     * subscribing to four enriching ones.
     */
    fun observeAllEntries(): Flow<List<LibraryEntry>>

    /** Series with watched episodes but no completion flag, most recently watched first. */
    fun observeContinueWatching(): Flow<List<ContinueWatchingShow>>

    /** The watched-episode log, newest first. */
    fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>>

    /**
     * Every episode the user scored, newest score first — the episodes tab of «تقييماتي».
     *
     * It deliberately does not filter by watched: the series screen lets an episode be scored
     * before it is marked watched, and that score is as real as any other.
     */
    fun observeRatedEpisodes(): Flow<List<RatedEpisode>>

    /**
     * Every dated viewing: watched movies, watched series and watched episodes, newest first.
     *
     * The stream is derived from the watched flags and their `watchedAt` dates, so it needs no
     * second table and stays correct for data imported from the web or written by another screen.
     */
    fun observeWatchLog(): Flow<List<WatchLogEntry>>

    /** Moves one viewing to [watchedAt]; the watched flag stays set. */
    suspend fun setWatchLogDate(entry: WatchLogEntry, watchedAt: Long)

    /** Clears the watched flag behind one viewing, which also removes it from the log. */
    suspend fun removeWatchLogEntry(entry: WatchLogEntry)

    /** Custom lists with item counts, in the user's own order. */
    fun observeLists(): Flow<List<CustomList>>

    /** Every folder of the hub, flat; [buildListsHub] turns them into the tree. */
    fun observeFolders(): Flow<List<ListFolder>>

    /** Ordered items of one custom list (mixed kinds). */
    fun observeListItems(listId: Long): Flow<List<ListItem>>

    /**
     * The works that match a smart list's rules, recomputed on every read.
     *
     * The stream is a single Room query over the cached catalog joined with the user's own rows,
     * so an item enters or leaves the list the moment the data behind it changes. Smart lists own
     * no `custom_list_items` rows.
     */
    fun observeSmartListItems(listId: Long, rules: SmartListRules): Flow<List<ListItem>>

    /** How many works the user hid from this smart list; drives «استعادة المخفي». */
    fun observeHiddenSmartItems(listId: Long): Flow<Int>

    /**
     * Pushes one work out of a smart list. The rules keep deciding the list; this only says that
     * this work is not wanted here, and it stays out until [restoreSmartListItems].
     */
    suspend fun hideSmartListItem(listId: Long, mediaType: String, mediaId: Long)

    /** Brings every hidden work of the list back; its rules are untouched. */
    suspend fun restoreSmartListItems(listId: Long)

    /** The list ids an item key currently belongs to, for the "add to list" sheet. */
    fun observeListIdsFor(itemKey: String): Flow<Set<Long>>

    /**
     * Live counters shown in the header. A [mediaType] narrows them to one kind so they can never
     * contradict the kind-filtered lists below them (null = the whole library).
     */
    fun observeStats(mediaType: String? = null): Flow<LibraryStats>

    suspend fun createList(name: String, description: String?, coverUrl: String?): Long

    /**
     * Creates a list and adds one item to it in a single transaction: a failure in either write
     * rolls both back, so a failed add can never leave behind an empty list nobody asked for.
     */
    suspend fun createListWithItem(
        name: String,
        description: String?,
        coverUrl: String?,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
    ): Long

    /** Creates a list backed by [rules]; its items are computed, never stored. */
    suspend fun createSmartList(name: String, description: String?, rules: SmartListRules): Long

    /**
     * How many works [rules] match right now, for a list being created (`listId` null) or edited.
     * The same rule query the list runs answers it, so the editor never promises a size the saved
     * list will not have.
     */
    suspend fun previewSmartList(rules: SmartListRules, listId: Long?): SmartListPreview

    /**
     * Replaces a smart list's rules. Passing null turns the row into a plain (empty) list, which is
     * the only way back from a rule set the user no longer wants.
     */
    suspend fun updateSmartRules(id: Long, rules: SmartListRules?)

    suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?)

    /** Replaces the visible row fields of a list (MODIFICATIONS §2.3). */
    suspend fun updateListFields(id: Long, fields: Set<ListField>)

    /** View mode, content kind and cover choice — the web's `viewType`/`contentType` knobs. */
    suspend fun updatePresentation(
        id: Long,
        viewMode: ListViewMode,
        contentType: String?,
        coverMode: ListCoverMode,
        coverItemKey: String?,
    )

    /**
     * The saved view of a list: how its items are ordered and which kind of item it shows.
     *
     * Both knobs belong to the list itself, so they survive a restart (docs/LISTS_REFERENCE_PROJECTS.md
     * §4 — a view that saves fields, order, filter and shape).
     */
    suspend fun updateListView(id: Long, sortMode: ListSortMode, typeFilter: ListTypeFilter)

    /** Moves a list into [folderId] (null = library root). */
    suspend fun moveListToFolder(listId: Long, folderId: Long?)

    suspend fun createFolder(name: String, parentId: Long?): Long

    suspend fun renameFolder(id: Long, name: String)

    /** Re-parents a folder; a move into its own subtree is refused. */
    suspend fun moveFolder(id: Long, parentId: Long?)

    /** Removes a folder but keeps its contents: child folders and lists move up one level. */
    suspend fun deleteFolder(id: Long)

    suspend fun deleteList(id: Long)

    /** Adds one item to the list (idempotent, appended at the end). */
    suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot)

    /**
     * Adds several items at once, inserted after [afterKey] (or appended when null), in order and
     * without duplicates (MODIFICATIONS §2.4).
     */
    suspend fun addItems(
        listId: Long,
        items: List<Pair<ListItemRef, ListItemSnapshot>>,
        afterKey: String? = null,
    )

    suspend fun removeFromList(listId: Long, itemKey: String)

    /**
     * Removes several items at once and returns the removed rows, so the caller can undo the
     * deletion.
     *
     * The remaining items are renumbered, and the returned rows keep the positions they had — an
     * undo therefore puts every item back exactly where it was.
     */
    suspend fun removeItems(listId: Long, itemKeys: List<String>): List<ListItem>

    /**
     * Puts removed items back into the list and restores the order the list had before the
     * removal.
     *
     * [orderedKeys] is the list's full key order from before the removal — including the keys of
     * [items] — because a removal renumbers the rows that stayed, so the positions alone no longer
     * say where a restored item belongs.
     */
    suspend fun restoreItems(listId: Long, items: List<ListItem>, orderedKeys: List<String>)

    /** Persists a new order; [orderedKeys] are the item keys in their final positions. */
    suspend fun reorderList(listId: Long, orderedKeys: List<String>)

    suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?)

    suspend fun setItemImage(listId: Long, itemKey: String, path: String?)

    /**
     * The web's whole personal object for one item, in one write:
     * `rating` (10-point scale, half stars) / `liked` / `review` / `watchedDate` / `reviewed`.
     */
    suspend fun setItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    )

    /**
     * Both images of an item: the local file paths the app renders, plus the web's original values
     * (`data:` URI or URL) kept so the data can travel back to the web (transition plan §4).
     */
    suspend fun setItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    )

    /** Item keys already present, so an expansion can mark them as added. */
    suspend fun existingItemKeys(listId: Long): Set<String>

    /** Snapshot used by the export/share dialog, or `null` when the list is gone. */
    suspend fun exportList(listId: Long): CustomListExport?
}
