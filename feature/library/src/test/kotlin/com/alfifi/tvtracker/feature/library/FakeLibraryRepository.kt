package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [LibraryRepository] used by the library ViewModel tests. */
internal class FakeLibraryRepository : LibraryRepository {

    val stats = MutableStateFlow(LibraryStats())
    val watchlist = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val watched = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val rated = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val episodes = MutableStateFlow<List<WatchedEpisode>>(emptyList())
    val lists = MutableStateFlow<List<CustomList>>(emptyList())
    val listItems = MutableStateFlow<Map<Long, List<LibraryItem>>>(emptyMap())
    val memberships = MutableStateFlow<Set<Long>>(emptySet())

    val requestedKinds = mutableListOf<String?>()
    val created = mutableListOf<Triple<String, String?, String?>>()
    val updated = mutableListOf<Long>()
    val deleted = mutableListOf<Long>()
    val duplicated = mutableListOf<Long>()
    val added = mutableListOf<Pair<Long, Long>>()
    val removed = mutableListOf<Pair<Long, Long>>()
    val reordered = mutableListOf<Pair<Long, List<String>>>()
    val exported = mutableListOf<Long>()

    var exportResult: CustomListExport? = null
    private var nextListId = 100L

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> {
        requestedKinds += mediaType
        return watchlist
    }

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> = watched

    override fun observeRated(): Flow<List<LibraryEntry>> = rated

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> = episodes

    override fun observeLists(): Flow<List<CustomList>> = lists

    override fun observeListItems(listId: Long): Flow<List<LibraryItem>> =
        listItems.map { items -> items[listId].orEmpty() }

    override fun observeListIdsFor(mediaId: Long, mediaType: String): Flow<Set<Long>> = memberships

    override fun observeStats(): Flow<LibraryStats> = stats

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long {
        created += Triple(name, description, coverUrl)
        return nextListId++
    }

    override suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?) {
        updated += id
    }

    override suspend fun deleteList(id: Long) {
        deleted += id
    }

    override suspend fun duplicateList(id: Long): Long? {
        duplicated += id
        return nextListId++
    }

    override suspend fun addToList(listId: Long, media: MediaSummary) {
        added += listId to media.mediaId
    }

    override suspend fun removeFromList(listId: Long, mediaId: Long, mediaType: String) {
        removed += listId to mediaId
    }

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) {
        reordered += listId to orderedKeys
    }

    override suspend fun exportList(listId: Long): CustomListExport? {
        exported += listId
        return exportResult
    }
}

@Suppress("LongParameterList")
internal fun libraryEntry(
    mediaId: Long,
    mediaType: String = "movie",
    title: String = "Title $mediaId",
    userRating: Double? = null,
    isLiked: Boolean = false,
    isInWatchlist: Boolean = false,
    isWatched: Boolean = false,
    updatedAt: Long = 1L,
) = LibraryEntry(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = "/p$mediaId.jpg",
    backdropPath = null,
    userRating = userRating,
    review = null,
    isLiked = isLiked,
    isInWatchlist = isInWatchlist,
    isWatched = isWatched,
    watchedAt = null,
    updatedAt = updatedAt,
)

internal fun libraryItem(
    mediaId: Long,
    position: Int,
    mediaType: String = "movie",
    title: String = "Title $mediaId",
) = LibraryItem(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = "/p$mediaId.jpg",
    position = position,
)

internal fun customList(
    id: Long,
    name: String = "List $id",
    itemCount: Int = 0,
) = CustomList(
    id = id,
    name = name,
    description = null,
    coverUrl = null,
    itemCount = itemCount,
    createdAt = 1L,
    sortOrder = id.toInt(),
)

internal fun mediaSummary(mediaId: Long, mediaType: String = "movie") = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = "Title $mediaId",
    originalTitle = null,
    posterPath = "/p$mediaId.jpg",
    backdropPath = null,
    overview = null,
    voteAverage = 7.0,
    releaseDate = "2026-01-01",
)
