package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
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

    /** The watched-episode log, newest first. */
    fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>>

    /** Custom lists with item counts, in the user's own order. */
    fun observeLists(): Flow<List<CustomList>>

    /** Ordered items of one custom list (mixed kinds). */
    fun observeListItems(listId: Long): Flow<List<ListItem>>

    /** The list ids an item key currently belongs to, for the "add to list" sheet. */
    fun observeListIdsFor(itemKey: String): Flow<Set<Long>>

    /**
     * Live counters shown in the header. A [mediaType] narrows them to one kind so they can never
     * contradict the kind-filtered lists below them (null = the whole library).
     */
    fun observeStats(mediaType: String? = null): Flow<LibraryStats>

    suspend fun createList(name: String, description: String?, coverUrl: String?): Long

    suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?)

    /** Replaces the visible row fields of a list (MODIFICATIONS §2.3). */
    suspend fun updateListFields(id: Long, fields: Set<ListField>)

    suspend fun deleteList(id: Long)

    /** Copies a list and its items (fresh positions), returning the new id. */
    suspend fun duplicateList(id: Long): Long?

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

    /** Persists a new order; [orderedKeys] are the item keys in their final positions. */
    suspend fun reorderList(listId: Long, orderedKeys: List<String>)

    suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?)

    suspend fun setItemImage(listId: Long, itemKey: String, path: String?)

    /** Item keys already present, so an expansion can mark them as added. */
    suspend fun existingItemKeys(listId: Long): Set<String>

    /** Snapshot used by the export/share dialog, or `null` when the list is gone. */
    suspend fun exportList(listId: Long): CustomListExport?
}
