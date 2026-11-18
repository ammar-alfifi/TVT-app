package com.alfifi.tvtracker.feature.profile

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
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The watch log's slice of the library repository, in memory.
 *
 * Every other method belongs to the library feature and is not exercised by this screen, so it
 * fails loudly instead of pretending to work.
 */
internal class FakeLogRepository : LibraryRepository {

    val log = MutableStateFlow<List<WatchLogEntry>>(emptyList())
    val dateWrites = mutableListOf<Pair<WatchLogEntry, Long>>()
    val removals = mutableListOf<WatchLogEntry>()

    override fun observeWatchLog(): Flow<List<WatchLogEntry>> = log

    override suspend fun setWatchLogDate(entry: WatchLogEntry, watchedAt: Long) {
        dateWrites += entry to watchedAt
    }

    override suspend fun removeWatchLogEntry(entry: WatchLogEntry) {
        removals += entry
    }

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> = unused()

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> = unused()

    override fun observeRated(): Flow<List<LibraryEntry>> = unused()

    override fun observeLiked(): Flow<List<LibraryEntry>> = unused()

    override fun observeAllEntries(): Flow<List<LibraryEntry>> = unused()

    override fun observeContinueWatching(): Flow<List<ContinueWatchingShow>> = unused()

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> = unused()

    override fun observeRatedEpisodes(): Flow<List<RatedEpisode>> = unused()

    override fun observeLists(): Flow<List<CustomList>> = unused()

    override fun observeFolders(): Flow<List<ListFolder>> = unused()

    override fun observeListItems(listId: Long): Flow<List<ListItem>> = unused()

    override fun observeSmartListItems(
        listId: Long,
        rules: SmartListRules,
    ): Flow<List<ListItem>> = unused()

    override fun observeHiddenSmartItems(listId: Long): Flow<Int> = unused()

    override suspend fun hideSmartListItem(listId: Long, mediaType: String, mediaId: Long) = unused()

    override suspend fun restoreSmartListItems(listId: Long) = unused()

    override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> = unused()

    override fun observeStats(mediaType: String?): Flow<LibraryStats> = unused()

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long =
        unused()

    override suspend fun createSmartList(
        name: String,
        description: String?,
        rules: SmartListRules,
    ): Long = unused()

    override suspend fun previewSmartList(rules: SmartListRules, listId: Long?): SmartListPreview =
        unused()

    override suspend fun updateSmartRules(id: Long, rules: SmartListRules?) = unused()

    override suspend fun updateList(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
    ) = unused()

    override suspend fun updateListFields(id: Long, fields: Set<ListField>) = unused()

    override suspend fun updatePresentation(
        id: Long,
        viewMode: ListViewMode,
        contentType: String?,
        coverMode: ListCoverMode,
        coverItemKey: String?,
    ) = unused()

    override suspend fun updateListView(
        id: Long,
        sortMode: ListSortMode,
        typeFilter: ListTypeFilter,
    ) = unused()

    override suspend fun moveListToFolder(listId: Long, folderId: Long?) = unused()

    override suspend fun createFolder(name: String, parentId: Long?): Long = unused()

    override suspend fun renameFolder(id: Long, name: String) = unused()

    override suspend fun moveFolder(id: Long, parentId: Long?) = unused()

    override suspend fun deleteFolder(id: Long) = unused()

    override suspend fun deleteList(id: Long) = unused()

    override suspend fun addToList(
        listId: Long,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
    ) = unused()

    override suspend fun createListWithItem(
        name: String,
        description: String?,
        coverUrl: String?,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
    ): Long = unused()

    override suspend fun addItems(
        listId: Long,
        items: List<Pair<ListItemRef, ListItemSnapshot>>,
        afterKey: String?,
    ) = unused()

    override suspend fun removeFromList(listId: Long, itemKey: String) = unused()

    override suspend fun removeItems(listId: Long, itemKeys: List<String>): List<ListItem> =
        unused()

    override suspend fun restoreItems(
        listId: Long,
        items: List<ListItem>,
        orderedKeys: List<String>,
    ) = unused()

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) = unused()

    override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) = unused()

    override suspend fun setItemImage(listId: Long, itemKey: String, path: String?) = unused()

    override suspend fun setItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) = unused()

    override suspend fun setItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) = unused()

    override suspend fun existingItemKeys(listId: Long): Set<String> = unused()

    override suspend fun exportList(listId: Long): CustomListExport? = unused()

    private fun unused(): Nothing = error("not used by the watch log")
}
