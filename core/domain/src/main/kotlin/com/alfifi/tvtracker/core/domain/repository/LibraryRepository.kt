package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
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

    /** Ordered items of one custom list. */
    fun observeListItems(listId: Long): Flow<List<LibraryItem>>

    /** The list ids a title currently belongs to, for the "add to list" sheet. */
    fun observeListIdsFor(mediaId: Long, mediaType: String): Flow<Set<Long>>

    /** Live counters shown in the header. */
    fun observeStats(): Flow<LibraryStats>

    suspend fun createList(name: String, description: String?, coverUrl: String?): Long

    suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?)

    suspend fun deleteList(id: Long)

    /** Copies a list and its items (fresh positions), returning the new id. */
    suspend fun duplicateList(id: Long): Long?

    /** Adds a title to the list (idempotent, appended at the end). */
    suspend fun addToList(listId: Long, media: MediaSummary)

    suspend fun removeFromList(listId: Long, mediaId: Long, mediaType: String)

    /** Persists a new order; [orderedKeys] are the item keys in their final positions. */
    suspend fun reorderList(listId: Long, orderedKeys: List<String>)

    /** Snapshot used by the export/share dialog, or `null` when the list is gone. */
    suspend fun exportList(listId: Long): CustomListExport?
}
