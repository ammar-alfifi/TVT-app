package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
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
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [LibraryRepository] used by the library ViewModel tests. */
internal class FakeLibraryRepository : LibraryRepository {

    val stats = MutableStateFlow(LibraryStats())
    val watchlist = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val watched = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val rated = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val liked = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val entries = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val episodes = MutableStateFlow<List<WatchedEpisode>>(emptyList())
    val ratedEpisodes = MutableStateFlow<List<RatedEpisode>>(emptyList())
    val watchLog = MutableStateFlow<List<WatchLogEntry>>(emptyList())
    val continueWatching = MutableStateFlow<List<ContinueWatchingShow>>(emptyList())
    val lists = MutableStateFlow<List<CustomList>>(emptyList())
    val listItems = MutableStateFlow<Map<Long, List<ListItem>>>(emptyMap())
    val memberships = MutableStateFlow<Set<Long>>(emptySet())

    val created = mutableListOf<Triple<String, String?, String?>>()
    val updated = mutableListOf<Long>()
    val deleted = mutableListOf<Long>()
    val added = mutableListOf<Pair<Long, String>>()
    val addedItems = mutableListOf<Pair<Long, Pair<ListItemRef, ListItemSnapshot>>>()
    val removed = mutableListOf<Pair<Long, String>>()
    val reordered = mutableListOf<Pair<Long, List<String>>>()
    val exported = mutableListOf<Long>()
    val itemRatings = mutableListOf<Triple<Long, String, Double?>>()
    var lastReviewed: Boolean? = null
    val fieldUpdates = mutableListOf<Pair<Long, Set<ListField>>>()
    val folders = MutableStateFlow<List<ListFolder>>(emptyList())
    val presentations = mutableListOf<Long>()
    val coverUpdates = mutableListOf<Triple<Long, ListCoverMode, String?>>()
    val restored = mutableListOf<Pair<Long, List<String>>>()
    val viewUpdates = mutableListOf<Triple<Long, ListSortMode, ListTypeFilter>>()
    val movedToFolder = mutableListOf<Pair<Long, Long?>>()
    val logDates = mutableListOf<Pair<WatchLogEntry, Long>>()
    val logRemovals = mutableListOf<WatchLogEntry>()
    val createdFolders = mutableListOf<Pair<String, Long?>>()

    /** Wired by a test to make every write fail, the way a Room call that cannot store would. */
    var failWrites = false

    /** Wired by a test to make item removals fail, the way a Room call that cannot store would. */
    var failRemoveItems = false

    /** Wired by a test to make item restorations fail, the way a Room call that cannot store would. */
    var failRestoreItems = false

    /** Wired by a test to make the list's order/filter update fail, the way a Room call would. */
    var failViewUpdates = false

    /** Every whole-personal write, so a test can assert what an undo wrote back. */
    val personalWrites = mutableListOf<PersonalWrite>()

    /** One [setItemPersonal] call, verbatim. */
    data class PersonalWrite(
        val listId: Long,
        val itemKey: String,
        val rating: Double?,
        val isLiked: Boolean,
        val review: String?,
        val watchedDate: Long?,
        val reviewed: Boolean,
    )

    /** Every hide the screen asked for, as (listId, mediaType, mediaId). */

    var exportResult: CustomListExport? = null
    private var nextListId = 100L

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> {
        return watchlist
    }

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> = watched

    override fun observeRated(): Flow<List<LibraryEntry>> = rated

    override fun observeLiked(): Flow<List<LibraryEntry>> = liked

    override fun observeAllEntries(): Flow<List<LibraryEntry>> = entries

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> = episodes

    override fun observeRatedEpisodes(): Flow<List<RatedEpisode>> = ratedEpisodes

    override fun observeWatchLog(): Flow<List<WatchLogEntry>> = watchLog

    override fun observeContinueWatching(): Flow<List<ContinueWatchingShow>> = continueWatching

    override suspend fun setWatchLogDate(entry: WatchLogEntry, watchedAt: Long) {
        logDates += entry to watchedAt
    }

    override suspend fun removeWatchLogEntry(entry: WatchLogEntry) {
        logRemovals += entry
    }

    override fun observeLists(): Flow<List<CustomList>> = lists

    /** The row itself: the fakes store the same list here, so freshness is trivially the same. */
    override suspend fun currentList(id: Long): CustomList? = lists.value.firstOrNull { it.id == id }

    override fun observeListItems(listId: Long): Flow<List<ListItem>> =
        listItems.map { items -> items[listId].orEmpty() }
    override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> = memberships

    override fun observeStats(mediaType: String?): Flow<LibraryStats> {
        return stats
    }

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long {
        created += Triple(name, description, coverUrl)
        return nextListId++
    }

    override suspend fun createListWithItem(
        name: String,
        description: String?,
        coverUrl: String?,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
    ): Long {
        // Atomic like the Room transaction: a failing write rolls the fresh list back with it.
        if (failWrites) error("wired write failure")
        val id = createList(name, description, coverUrl)
        addToList(id, ref, snapshot)
        return id
    }

    override suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?) {
        updated += id
    }
    override suspend fun deleteList(id: Long) {
        deleted += id
    }

    override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) {
        if (failWrites) error("wired write failure")
        added += listId to ref.itemKey
    }

    override suspend fun updateListFields(id: Long, fields: Set<ListField>) {
        fieldUpdates += id to fields
    }

    override suspend fun addItems(
        listId: Long,
        items: List<Pair<ListItemRef, ListItemSnapshot>>,
        afterKey: String?,
    ) {
        items.forEach { (ref, snapshot) ->
            added += listId to ref.itemKey
            addedItems += listId to (ref to snapshot)
        }
    }

    override suspend fun removeFromList(listId: Long, itemKey: String) {
        if (failWrites) error("wired write failure")
        removed += listId to itemKey
    }

    override suspend fun removeItems(listId: Long, itemKeys: List<String>): List<ListItem> {
        if (failRemoveItems) error("wired write failure")
        val current = listItems.value[listId].orEmpty()
        val taken = current.filter { item -> item.itemKey in itemKeys }
        listItems.value = listItems.value + (listId to current.filterNot { it.itemKey in itemKeys })
        removed += itemKeys.map { listId to it }
        return taken
    }

    override suspend fun restoreItems(listId: Long, items: List<ListItem>, orderedKeys: List<String>) {
        if (failRestoreItems) error("wired write failure")
        restored += listId to orderedKeys
        val current = listItems.value[listId].orEmpty()
        val merged = (current + items).distinctBy { it.itemKey }
        val ordered = orderedKeys.mapNotNull { key -> merged.firstOrNull { it.key == key } }
        val renumbered = ordered.mapIndexed { index, item -> item.copy(position = index) }
        listItems.value = listItems.value + (listId to renumbered)
    }

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) {
        if (failWrites) error("wired write failure")
        reordered += listId to orderedKeys
    }

    override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) {
        if (failWrites) error("wired write failure")
        itemRatings += Triple(listId, itemKey, rating)
    }

    override suspend fun setItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) {
        if (failWrites) error("wired write failure")
        personalWrites += PersonalWrite(listId, itemKey, rating, isLiked, review, watchedDate, reviewed)
        itemRatings += Triple(listId, itemKey, rating)
        lastReviewed = reviewed
    }

    override suspend fun setItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) = Unit

    override fun observeFolders(): Flow<List<ListFolder>> = folders

    override suspend fun updatePresentation(
        id: Long,
        viewMode: ListViewMode,
        contentType: String?,
        coverMode: ListCoverMode,
        coverItemKey: String?,
    ) {
        presentations += id
        coverUpdates += Triple(id, coverMode, coverItemKey)
    }

    override suspend fun updateListView(id: Long, sortMode: ListSortMode, typeFilter: ListTypeFilter) {
        if (failViewUpdates) error("wired write failure")
        viewUpdates += Triple(id, sortMode, typeFilter)
        lists.value = lists.value.map { list ->
            if (list.id == id) list.copy(sortMode = sortMode, typeFilter = typeFilter) else list
        }
    }

    override suspend fun moveListToFolder(listId: Long, folderId: Long?) {
        movedToFolder += listId to folderId
    }

    override suspend fun createFolder(name: String, parentId: Long?): Long {
        createdFolders += name to parentId
        return 1L
    }

    override suspend fun renameFolder(id: Long, name: String) = Unit

    override suspend fun deleteFolder(id: Long) = Unit

    override suspend fun existingItemKeys(listId: Long): Set<String> =
        listItems.value[listId].orEmpty().map { it.itemKey }.toSet()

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
    review: String? = null,
    isLiked: Boolean = false,
    isInWatchlist: Boolean = false,
    isWatched: Boolean = false,
    watchedAt: Long? = null,
    createdAt: Long = 0,
    ratedAt: Long? = null,
    updatedAt: Long = 1L,
    genreIds: List<Int> = emptyList(),
    originCountries: List<String> = emptyList(),
    originalLanguage: String? = null,
) = LibraryEntry(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = "/p$mediaId.jpg",
    backdropPath = null,
    userRating = userRating,
    review = review,
    isLiked = isLiked,
    isInWatchlist = isInWatchlist,
    isWatched = isWatched,
    watchedAt = watchedAt,
    updatedAt = updatedAt,
    createdAt = createdAt,
    ratedAt = ratedAt,
    genreIds = genreIds,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
)

@Suppress("LongParameterList")
internal fun ratedEpisode(
    showId: Long = 9,
    season: Int = 1,
    episode: Int = 1,
    showTitle: String = "Show $showId",
    episodeTitle: String? = "Episode $episode",
    rating: Double? = 8.0,
    isLiked: Boolean = false,
    review: String? = null,
    ratedAt: Long? = 100L,
    watchedAt: Long? = null,
) = RatedEpisode(
    episodeId = showId * 100 + season * 10 + episode,
    showId = showId,
    mediaType = "tv",
    showTitle = showTitle,
    posterPath = "/p$showId.jpg",
    backdropPath = null,
    season = season,
    episode = episode,
    episodeTitle = episodeTitle,
    stillPath = "/still-$season-$episode.jpg",
    rating = rating,
    isLiked = isLiked,
    review = review,
    ratedAt = ratedAt,
    watchedAt = watchedAt,
)

internal fun libraryItem(
    mediaId: Long,
    position: Int,
    mediaType: String = "movie",
    title: String = "Title $mediaId",
    addedAt: Long = position.toLong(),
    personalRating: Double? = null,
    year: Int? = null,
) = ListItem(
    itemKey = if (mediaType == "tv") "tv:$mediaId" else "movie:$mediaId",
    itemType = if (mediaType == "tv") {
        com.alfifi.tvtracker.core.domain.model.ListItemType.TV
    } else {
        com.alfifi.tvtracker.core.domain.model.ListItemType.MOVIE
    },
    title = title,
    subtitle = null,
    workTitle = null,
    imagePath = "/p$mediaId.jpg",
    imageKind = com.alfifi.tvtracker.core.domain.model.ListImageKind.POSTER,
    personalRating = personalRating,
    customImagePath = null,
    position = position,
    addedAt = addedAt,
    meta = year?.let { com.alfifi.tvtracker.core.domain.model.ListMeta(year = it) },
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
    releaseDate = "2026-01-01",
)

/** Enrichment double: no network, but the pending counter can be driven by a test. */
internal class FakeListEnrichmentRepository : ListEnrichmentRepository {

    val pending = MutableStateFlow(0)
    val enrichedBatches = mutableListOf<Pair<Long, Int>>()
    var resolved: ((ListItemRef) -> ListItemSnapshot?)? = null

    override suspend fun resolve(ref: ListItemRef) = resolved?.invoke(ref)

    override suspend fun enrichList(listId: Long, limit: Int): Int {
        enrichedBatches += listId to limit
        return 0
    }

    override suspend fun enrichUndrawn(listId: Long, limit: Int): Int = 0

    override suspend fun enrichSmartList(listId: Long, window: Int, limit: Int): Int = 0

    override fun observeSmartPendingCount(listId: Long, window: Int) = pending

    override fun observePendingCount(listId: Long): Flow<Int> = pending
}

/** Export double: the web payload can be stubbed, the app payload comes from the fake list. */
internal class FakeWebExportRepository : com.alfifi.tvtracker.core.domain.repository.WebExportRepository {

    var backup: String? = null
    var listPayload: String? = null

    override suspend fun exportBackup(): String? = backup

    override suspend fun exportList(listId: Long): String? = listPayload
}

/** Signed-out cloud double: every share attempt is refused, like a missing session. */
internal class FakeCloudBackupRepository : CloudBackupRepository {

    override val lastBackupAt: Flow<Long?> = MutableStateFlow(null)
    var listShareResult: CloudResult<String> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    var revokeListResult: CloudResult<Unit> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    var lastListShareName: String? = null
    var lastListShareId: String? = null
    var lastRevokeListName: String? = null
    var lastRevokeListId: String? = null

    override suspend fun backupNow(): CloudResult<BackupReceipt> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun restore(): CloudResult<RestoreReceipt> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun publishProfileShare(
        scope: ProfileShareScope,
        rotate: Boolean,
    ): CloudResult<String> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun publishListShare(
        listName: String,
        listId: String?,
        rotate: Boolean,
    ): CloudResult<String> {
        lastListShareName = listName
        lastListShareId = listId
        return listShareResult
    }

    override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> {
        lastRevokeListName = listName
        lastRevokeListId = listId
        return revokeListResult
    }

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun fetchPublicDocument(
        username: String,
        token: String,
    ): CloudResult<PublicProfileDocument> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
}
