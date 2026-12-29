package com.alfifi.tvtracker.core.data.repository
import com.alfifi.tvtracker.core.data.di.ApplicationScope
import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.data.mapper.ListMetaCodec
import com.alfifi.tvtracker.core.data.mapper.toCustomList
import com.alfifi.tvtracker.core.data.mapper.toLibraryEntry
import com.alfifi.tvtracker.core.data.mapper.toListFolder
import com.alfifi.tvtracker.core.data.mapper.toListItem
import com.alfifi.tvtracker.core.data.mapper.toListItemEntity
import com.alfifi.tvtracker.core.data.mapper.toRatedEpisode
import com.alfifi.tvtracker.core.data.mapper.toWatchedEpisode
import com.alfifi.tvtracker.core.data.mapper.webTitleOrEmpty
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.CustomListKind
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
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Library store: thin, flow-first projections over the personal tables plus the custom-list CRUD.
 * All ordering (list positions, list sort order) is persisted, so a drag survives process death
 * and rotation by construction — Room is the single source of truth.
 */
@Singleton
@Suppress("TooManyFunctions")
class LibraryRepositoryImpl @Inject constructor(
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val customListDao: CustomListDao,
    private val smartListDao: SmartListDao,
    private val smartLists: SmartListRepository,
    private val listFolderDao: ListFolderDao,
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
    private val seasonNumberingDao: SeasonNumberingDao,
    private val contentFilter: ContentFilterSettings,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : LibraryRepository {

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> =
        watchlistSource(mediaType)
            .map { rows -> rows.map { it.toLibraryEntry() } }
            .enrich()

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> =
        watchedSource(mediaType)
            .map { rows -> rows.map { it.toLibraryEntry() } }
            .enrich()

    override fun observeRated(): Flow<List<LibraryEntry>> =
        userMediaDao.observeRated()
            .map { rows -> rows.map { it.toLibraryEntry() } }
            .enrich()

    override fun observeLiked(): Flow<List<LibraryEntry>> =
        userMediaDao.observeLiked()
            .map { rows -> rows.map { it.toLibraryEntry() } }
            .enrich()

    override fun observeAllEntries(): Flow<List<LibraryEntry>> =
        userMediaDao.observeAllRows()
            .map { rows -> rows.map { it.toLibraryEntry() } }

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> =
        episodeDao.observeWatched().map { rows -> rows.map { it.toWatchedEpisode() } }

    override fun observeRatedEpisodes(): Flow<List<RatedEpisode>> =
        combine(episodeDao.observeRated(), sharedShowShelf) { episodes, rows ->
            val shows = rows.associateBy { it.mediaId to it.mediaType }
            episodes.map { episode ->
                episode.toRatedEpisode(shows[episode.showId to episode.mediaType])
            }
        }

    override fun observeContinueWatching(): Flow<List<ContinueWatchingShow>> =
        combine(sharedShowShelf, episodeDao.observeWatched()) { rows, episodes ->
            val showsById = rows.associateBy { it.mediaId to it.mediaType }
            episodes
                .filter { it.watchedAt != null }
                .groupBy { it.showId to it.mediaType }
                .mapNotNull { (key, watched) ->
                    val show = showsById[key]
                    if (show == null || show.isWatched) return@mapNotNull null
                    val last = watched.maxWithOrNull(
                        compareBy({ it.watchedAt ?: 0L }, { it.season }, { it.episode }),
                    ) ?: return@mapNotNull null
                    val next = resumePoint(key.first, key.second, watched, last.season)
                    ContinueWatchingShow(
                        mediaId = key.first,
                        // A row without a title cannot be drawn: the rail shows name and artwork,
                        // and an empty card is worse than no card. A raw web key is not a name.
                        title = show.title.webTitleOrEmpty().ifBlank { return@mapNotNull null },
                        posterPath = show.posterPath,
                        backdropPath = show.backdropPath,
                        lastEpisodeStillPath = last.stillPath,
                        watchedEpisodes = watched.size,
                        lastSeason = last.season,
                        lastEpisode = last.episode,
                        nextSeason = next.first,
                        nextEpisode = next.second,
                        lastWatchedAt = last.watchedAt ?: 0L,
                    )
                }
                // The stored watch date orders the rail on purpose: an edited old date moves the log, never the rail.
                .sortedByDescending { it.lastWatchedAt }
        }

    override fun observeWatchLog(): Flow<List<WatchLogEntry>> =
        combine(sharedShowShelf, episodeDao.observeWatched()) { rows, episodes ->
            val showsById = rows.associateBy { it.mediaId to it.mediaType }
            // A completed series is one log entry, not one entry per episode: bulk completion and
            // backfill write the same date to every episode, and listing them all would bury the
            // rest of the log under a single show.
            val completedShows = rows.filter { it.isWatched && it.mediaType == "tv" }
                .map { it.mediaId to it.mediaType }
                .toSet()
            buildList {
                rows.forEach { row ->
                    val watchedAt = row.watchedAt
                    if (row.isWatched && watchedAt != null) {
                        add(
                            WatchLogEntry(
                                mediaId = row.mediaId,
                                mediaType = row.mediaType,
                                title = row.title,
                                posterPath = row.posterPath,
                                backdropPath = row.backdropPath,
                                watchedAt = watchedAt,
                                genreIds = row.genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                                originCountries = row.originCountries?.split(',')
                                    ?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                                originalLanguage = row.originalLanguage,
                            ),
                        )
                    }
                }
                episodes.forEach { episode ->
                    val watchedAt = episode.watchedAt ?: return@forEach
                    if ((episode.showId to episode.mediaType) in completedShows) return@forEach
                    val show = showsById[episode.showId to episode.mediaType]
                    add(
                        WatchLogEntry(
                            mediaId = episode.showId,
                            mediaType = episode.mediaType,
                            // An episode can be marked before the show has a tracking row; the row
                            // is optional, the episode itself is the source of the viewing.
                            title = show?.title.orEmpty(),
                            posterPath = show?.posterPath,
                            backdropPath = show?.backdropPath,
                            stillPath = episode.stillPath,
                            season = episode.season,
                            episode = episode.episode,
                            episodeTitle = episode.title,
                            watchedAt = watchedAt,
                            genreIds = show?.genres?.split(',')
                                ?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                            originCountries = show?.originCountries?.split(',')
                                ?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                            originalLanguage = show?.originalLanguage,
                        ),
                    )
                }
            }.sortedWith(
                compareByDescending<WatchLogEntry> { it.watchedAt }
                    .thenByDescending { it.season ?: -1 }
                    .thenByDescending { it.episode ?: -1 },
            )
        }
            // Collectors live in `viewModelScope` (Main): a history of a few thousand rows must not
            // be rebuilt and sorted on the frame thread on every write.
            .flowOn(Dispatchers.Default)

    override suspend fun setWatchLogDate(entry: WatchLogEntry, watchedAt: Long) {
        if (entry.isEpisode) setEpisodeLogDate(entry, watchedAt) else setTitleLogDate(entry, watchedAt)
    }

    private suspend fun setEpisodeLogDate(entry: WatchLogEntry, watchedAt: Long) {
        val season = entry.season
        val number = entry.episode
        if (season == null || number == null) return
        // Read-modify-write inside one transaction, as in DetailsRepositoryImpl.updateEpisode:
        // upsert writes every column, so a concurrent details write would otherwise be dropped.
        transactionRunner.run {
            val episode = episodeDao.get(entry.mediaId, entry.mediaType, season, number) ?: return@run
            // This editor used to write the date alone. On a row that had lost its flag the result
            // was an episode carrying a viewing date that no counter saw; and a future date leaked
            // into «هذا الشهر». Both rules now match the details screen.
            episodeDao.upsertAll(
                listOf(episode.copy(isWatched = true, watchedAt = watchedAt.coerceAtMost(now()))),
            )
        }
    }

    private suspend fun setTitleLogDate(entry: WatchLogEntry, watchedAt: Long) {
        // One transaction for the same reason as setEpisodeLogDate above.
        transactionRunner.run {
            val row = userMediaDao.get(entry.mediaId, entry.mediaType) ?: return@run
            // The series entry is the completion date; its episodes keep the dates they were
            // actually watched on, so clearing completion later reveals the real history again.
            userMediaDao.upsert(
                row.copy(
                    isWatched = true,
                    watchedAt = watchedAt.coerceAtMost(now()),
                    updatedAt = now(),
                ),
            )
        }
    }

    override suspend fun removeWatchLogEntry(entry: WatchLogEntry) {
        if (entry.isEpisode) removeEpisodeLogEntry(entry) else removeTitleLogEntry(entry)
    }

    private suspend fun removeEpisodeLogEntry(entry: WatchLogEntry) {
        val season = entry.season
        val number = entry.episode
        if (season == null || number == null) return
        transactionRunner.run {
            val episode = episodeDao.get(entry.mediaId, entry.mediaType, season, number) ?: return@run
            episodeDao.upsertAll(listOf(episode.copy(isWatched = false, watchedAt = null)))
            // Unwatching a counted episode un-completes the series, exactly as on the details
            // screen (DetailsRepositoryImpl.reopenCompletedSeries). A special or an orphan row
            // outside the sealed spine never completed it, so unchecking one keeps the title.
            val counted = episode.isWatched && seasonNumberingDao.countsTowardCompletion(
                entry.mediaId,
                entry.mediaType,
                season,
                number,
            )
            if (counted) {
                userMediaDao.get(entry.mediaId, entry.mediaType)?.let { row ->
                    if (row.isWatched) {
                        userMediaDao.upsert(row.copy(isWatched = false, watchedAt = null, updatedAt = now()))
                    }
                }
            }
        }
    }

    private suspend fun removeTitleLogEntry(entry: WatchLogEntry) {
        // One transaction over the series row and its episodes: a back-press cancels the caller's
        // ViewModel scope mid-loop, and committing the series row alone would leave the episodes
        // watched — the log would then show them as fresh entries the user never added.
        transactionRunner.run {
            val row = userMediaDao.get(entry.mediaId, entry.mediaType) ?: return@run
            val watched = if (entry.mediaType == "tv") {
                episodeDao.observeForShow(entry.mediaId, entry.mediaType).first().filter { it.isWatched }
            } else {
                emptyList()
            }
            userMediaDao.upsert(row.copy(isWatched = false, watchedAt = null, updatedAt = now()))
            episodeDao.upsertAll(watched.map { it.copy(isWatched = false, watchedAt = null) })
        }
    }

    /**
     * The hub's lists, with a smart list's materialised count and cover filled in.
     *
     * One read of the stats table per emission — never a preview per list. The stats flow runs the
     * freshness pass itself, so a write on any table the plan reads re-fills both the numbers and
     * the covers without a cache of stale previews.
     *
     * **One execution, shared.** The hub, the add-to-list sheet and both collectors of the list
     * screen all read this flow; `shareIn` keeps it one run per change for every reader.
     */
    override fun observeLists(): Flow<List<CustomList>> = sharedLists

    private val sharedLists: Flow<List<CustomList>> = combine(
        customListDao.observeSummaries(),
        customListDao.observeListCount(),
        smartLists.observeKinds(),
        smartLists.observeStats(),
    ) { summaries, count, kinds, stats ->
        // The rows and their count are two queries of one table, so they can disagree for a frame
        // while a write lands. An empty page over a non-empty table is not an answer, it is a
        // stale one: the hub painted «لا قوائم ولا مجلدات بعد» over seven lists until relaunch
        // (F7). The count is the fact that decides whether "nothing" is true.
        summaries.takeIf { it.isNotEmpty() || count == 0 }
            ?.map { summary -> summary.toCustomList(kinds[summary.id]).withSnapshot(stats[summary.id]) }
    }
        .filterNotNull()
        // No `flowOn`: the stats flow already runs its queries on Room's own executor, and keeping
        // this flow on its collector's context is what makes the share observable in a test.
        .shareIn(
            scope = appScope,
            // Five seconds covers a rotation and a quick hop between tabs; a closed hub stops the
            // queries at once instead of keeping the catalogue awake forever.
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            replay = 1,
        )

    /**
     * The row itself, not the shared flow: the editors must see what they just wrote (د1-3).
     *
     * Reusing the same summary projection keeps the answer identical to the hub's — only its age is
     * guaranteed to be zero; a smart list's counts come from its refreshed snapshot.
     */
    override suspend fun currentList(id: Long): CustomList? {
        val summary = customListDao.summary(id) ?: return null
        val kind = smartLists.observeKind(id).first()
        val stats = if (kind is CustomListKind.Smart) smartLists.stats(id) else null
        return summary.toCustomList(kind).withSnapshot(stats)
    }

    /** A smart list's tile and header come from the snapshot; a manual list keeps its own count. */
    private fun CustomList.withSnapshot(stats: SmartListStats?): CustomList = when {
        stats == null -> this
        else -> copy(
            itemCount = stats.totalCount,
            coverImagePath = stats.coverPath?.takeIf(String::isNotBlank) ?: coverImagePath,
        )
    }

    override fun observeFolders(): Flow<List<ListFolder>> =
        listFolderDao.observeAll().map { rows -> rows.map { it.toListFolder() } }

    override fun observeListItems(listId: Long): Flow<List<ListItem>> =
        customListDao.observeItems(listId).map { rows -> rows.map { it.toListItem() } }

    override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> =
        customListDao.observeListIdsFor(itemKey).map { it.toSet() }

    override fun observeStats(mediaType: String?): Flow<LibraryStats> = combine(
        userMediaDao.observeRatedCount(mediaType),
        userMediaDao.observeWatchedCount(mediaType),
        userMediaDao.observeWatchlistCount(mediaType),
        userMediaDao.observeLikedCount(mediaType),
    ) { rated, watched, watchlist, liked -> Counts(rated, watched, watchlist, liked) }
        .combine(episodeDao.observeWatchedCount(mediaType)) { counts, episodes -> counts to episodes }
        .combine(episodeDao.observeSealedSpine(mediaType)) { (counts, episodes), spine ->
            LibraryStats(
                rated = counts.rated,
                watched = counts.watched,
                watchlist = counts.watchlist,
                liked = counts.liked,
                watchedEpisodes = episodes,
                completedSeasons = spine.completedSeasonsCount(System.currentTimeMillis()),
            )
        }
        .combine(episodeDao.observeRatedCount(mediaType)) { stats, ratedEpisodes ->
            stats.copy(ratedEpisodes = ratedEpisodes)
        }
        // A heart on an episode is as much a like as one on a title. They are reported apart —
        // «١٢ عنواناً · ٣ حلقات» — because «أعجبني» lists titles only, and a single merged number
        // made the list look like it was missing three of them.
        .combine(episodeDao.observeLikedCount(mediaType)) { stats, likedEpisodes ->
            stats.copy(likedEpisodes = likedEpisodes)
        }

    /**
     * The three derived shelves' one read of `user_media`.
     *
     * Continue watching, the watch log and the rated-episode list all join episodes with their
     * show, and every one of them used to collect its own `SELECT * FROM user_media`: one write to
     * `episodes` re-read and re-grouped the whole table three times. One shared, narrow projection
     * answers all three, and it stops five seconds after the last shelf closes — the same shape the
     * hub's list flow already uses.
     */
    private val sharedShowShelf: Flow<List<LibraryShowRow>> = userMediaDao.observeShowShelf()
        .shareIn(
            scope = appScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            replay = 1,
        )

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long {
        val stamp = now()
        return customListDao.upsertList(
            CustomListEntity(
                name = name.trim(),
                description = description.cleaned(),
                coverUrl = coverUrl.cleaned(),
                createdAt = stamp,
                sortOrder = customListDao.maxSortOrder() + 1,
                updatedAt = stamp,
                // Every list the app creates carries its own web identity from the first write, so
                // an export/restore round trip on another device updates this list instead of
                // creating a twin. Rows that predate this keep a NULL id (`app-<id>`) on the wire.
                sourceId = UUID.randomUUID().toString(),
            ),
        )
    }

    override suspend fun createListWithFields(
        name: String,
        description: String?,
        coverUrl: String?,
        fields: Set<com.alfifi.tvtracker.core.domain.model.ListField>,
    ): Long {
        var id = 0L
        transactionRunner.run {
            id = createList(name, description, coverUrl)
            updateListFields(id, fields)
        }
        return id
    }

    override suspend fun createListWithItem(
        name: String,
        description: String?,
        coverUrl: String?,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
    ): Long {
        var id = 0L
        transactionRunner.run {
            id = createList(name, description, coverUrl)
            addToList(id, ref, snapshot)
        }
        return id
    }

    override suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?) =
        customListDao.updateListFields(id, name.trim(), description.cleaned(), coverUrl.cleaned(), now())

    override suspend fun updateListFields(id: Long, fields: Set<ListField>) =
        customListDao.updateFieldsConfig(id, ListFieldsCodec.encode(fields), now())

    override suspend fun updatePresentation(
        id: Long,
        viewMode: ListViewMode,
        contentType: String?,
        coverMode: ListCoverMode,
        coverItemKey: String?,
    ) = customListDao.updatePresentation(
        id = id,
        viewMode = viewMode.raw,
        contentType = contentType?.trim()?.takeIf { it.isNotEmpty() },
        coverMode = coverMode.raw,
        coverItemKey = coverItemKey?.takeIf { it.isNotEmpty() },
        updatedAt = now(),
    )

    override suspend fun moveListToFolder(listId: Long, folderId: Long?) =
        customListDao.moveToFolder(listId, folderId, now())

    override suspend fun updateListView(id: Long, sortMode: ListSortMode, typeFilter: ListTypeFilter) =
        customListDao.updateViewConfig(
            id = id,
            sortMode = sortMode.raw,
            typeFilter = typeFilter.raw,
        )

    override suspend fun createFolder(name: String, parentId: Long?): Long {
        val stamp = now()
        return listFolderDao.upsert(
            ListFolderEntity(
                name = name.trim(),
                parentId = parentId,
                sortOrder = nextFolderSortOrder(parentId),
                createdAt = stamp,
                updatedAt = stamp,
            ),
        )
    }

    override suspend fun renameFolder(id: Long, name: String) =
        listFolderDao.rename(id, name.trim(), now())

    override suspend fun deleteFolder(id: Long) = transactionRunner.run {
        // The web never loses a list with its folder: children move up one level.
        val folder = listFolderDao.get(id) ?: return@run
        listFolderDao.all()
            .filter { it.parentId == id }
            .forEach { listFolderDao.moveTo(it.id, folder.parentId, now()) }
        customListDao.allIdsInFolder(id).forEach { customListDao.moveToFolder(it, folder.parentId, now()) }
        listFolderDao.delete(id)
    }

    override suspend fun deleteList(id: Long) = transactionRunner.run {
        customListDao.deleteItemsOfList(id)
        // The definition and its exceptions belong to the list alone: nothing may be orphaned.
        smartListDao.deleteDefinition(id)
        smartListDao.clearExceptions(id)
        customListDao.deleteList(id)
    }

    override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) {
        val existing = customListDao.item(listId, ref.itemKey)
        customListDao.upsertItem(
            entity(
                listId = listId,
                ref = ref,
                snapshot = snapshot,
                position = existing?.position ?: (customListDao.maxPosition(listId) + 1),
                existing = existing,
            ),
        )
    }

    override suspend fun addItems(
        listId: Long,
        items: List<Pair<ListItemRef, ListItemSnapshot>>,
        afterKey: String?,
    ) {
        if (items.isEmpty()) return
        transactionRunner.run {
            val existingKeys = customListDao.itemKeysOf(listId).toSet()
            val fresh = items.filterNot { (ref, _) -> ref.itemKey in existingKeys }
            if (fresh.isEmpty()) return@run
            val current = customListDao.itemsOf(listId).map { it.itemKey }.toMutableList()
            val anchor = afterKey?.let { key -> current.indexOf(key).takeIf { it >= 0 }?.plus(1) }
            val insertAt = anchor ?: current.size
            fresh.forEach { (ref, snapshot) ->
                customListDao.upsertItem(
                    entity(listId, ref, snapshot, position = insertAt, existing = null),
                )
            }
            current.addAll(insertAt, fresh.map { it.first.itemKey })
            customListDao.writePositions(listId, current)
        }
    }

    override suspend fun removeFromList(listId: Long, itemKey: String) =
        customListDao.deleteItem(listId, itemKey)

    override suspend fun removeItems(listId: Long, itemKeys: List<String>): List<ListItem> {
        if (itemKeys.isEmpty()) return emptyList()
        val removed = mutableListOf<ListItem>()
        transactionRunner.run {
            itemKeys.forEach { key ->
                val row = customListDao.item(listId, key) ?: return@forEach
                removed += row.toListItem()
                customListDao.deleteItem(listId, key)
            }
            renumber(listId)
        }
        return removed
    }

    override suspend fun restoreItems(listId: Long, items: List<ListItem>, orderedKeys: List<String>) {
        if (items.isEmpty()) return
        transactionRunner.run {
            items.forEach { item -> customListDao.upsertItem(item.toListItemEntity(listId)) }
            // The removal renumbered the rows that stayed, so the order comes from the keys the
            // caller kept — not from the positions the rows carry.
            customListDao.writePositions(listId, orderedKeys)
        }
    }

    /** Rewrites the positions of a list so they are dense and follow the current order. */
    private suspend fun renumber(listId: Long) {
        customListDao.writePositions(listId, customListDao.itemsOf(listId).map { it.itemKey })
    }

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) {
        transactionRunner.run { customListDao.writePositions(listId, orderedKeys) }
    }

    override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) =
        customListDao.updateItemRating(listId, itemKey, RatingScale.normalize(rating))

    override suspend fun setItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) = customListDao.updateItemPersonal(
        listId = listId,
        itemKey = itemKey,
        rating = RatingScale.normalize(rating),
        isLiked = isLiked,
        review = review?.trim()?.take(MAX_REVIEW_LENGTH)?.takeIf { it.isNotEmpty() },
        watchedDate = watchedDate,
        reviewed = reviewed,
    )

    override suspend fun setItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) = customListDao.updateItemImages(
        listId = listId,
        itemKey = itemKey,
        primaryPath = primaryPath,
        primarySource = primarySource,
        secondaryPath = secondaryPath,
        secondarySource = secondarySource,
    )

    override suspend fun existingItemKeys(listId: Long): Set<String> =
        customListDao.itemKeysOf(listId).toSet()

    override suspend fun exportList(listId: Long): CustomListExport? {
        val list = customListDao.get(listId) ?: return null
        val definition = (smartLists.observeKind(listId).first() as? CustomListKind.Smart)?.definition
        val (items, truncated) = if (definition != null) {
            smartSnapshot(listId, definition, ListSortMode.fromRaw(list.sortMode))
        } else {
            customListDao.itemsOf(listId).map { it.toListItem() } to false
        }
        return CustomListExport(
            listName = list.name,
            description = list.description,
            items = items,
            exportedAt = now(),
            // A smart list stores no rows: its export is the answer its rules give right now (D-D).
            isSnapshot = definition != null,
            isTruncated = truncated,
        )
    }

    /**
     * Every row the rules answer with, in the list's own order.
     *
     * The cap is not silent: [SNAPSHOT_LIMIT] is what keeps a pathological list from building a
     * file the device cannot hold, and the export carries [CustomListExport.isTruncated] so the
     * dialog can say so.
     */
    private suspend fun smartSnapshot(
        listId: Long,
        definition: SmartListDefinition,
        sortMode: ListSortMode,
    ): Pair<List<ListItem>, Boolean> {
        val sort = sortMode.toSmartSort() ?: SmartListSort.RELEVANCE
        val total = smartLists.preview(definition, listId, sort).itemCount
        if (total == 0) return emptyList<ListItem>() to false
        val rows = smartLists.observePage(
            listId = listId,
            offset = 0,
            limit = minOf(total, SNAPSHOT_LIMIT),
        ).first().items
        return rows to (total > SNAPSHOT_LIMIT)
    }

    private fun entity(
        listId: Long,
        ref: ListItemRef,
        snapshot: ListItemSnapshot,
        position: Int,
        existing: CustomListItemEntity?,
    ): CustomListItemEntity = CustomListItemEntity(
        listId = listId,
        itemKey = ref.itemKey,
        itemType = ref.itemType.raw,
        position = position,
        title = snapshot.title,
        subtitle = snapshot.subtitle,
        workTitle = snapshot.workTitle,
        imagePath = snapshot.imagePath,
        imageKind = snapshot.imageKind.name,
        personalRating = existing?.personalRating,
        customImagePath = existing?.customImagePath,
        addedAt = existing?.addedAt ?: now(),
        isLiked = existing?.isLiked ?: false,
        review = existing?.review,
        watchedDate = existing?.watchedDate,
        reviewed = existing?.reviewed ?: false,
        ratedAt = existing?.ratedAt,
        secondaryImagePath = existing?.secondaryImagePath,
        customImageSource = existing?.customImageSource,
        secondaryImageSource = existing?.secondaryImageSource,
        // The add flow builds shallow snapshots — a title and a poster, no metadata — so an absent
        // meta must leave the column NULL rather than mark the row resolved: NULL is exactly what
        // tells enrichment to come back and fill the card's chips in.
        metaJson = if (ListMetaCodec.isAbsent(snapshot.meta)) {
            existing?.metaJson
        } else {
            ListMetaCodec.encode(snapshot.meta)
        },
        titleLang = TmdbLanguage.title,
    )

    private fun watchlistSource(mediaType: String?): Flow<List<UserMediaEntity>> =
        if (mediaType == null) {
            userMediaDao.observeWatchlistAll()
        } else {
            userMediaDao.observeWatchlist(mediaType)
        }

    private fun watchedSource(mediaType: String?): Flow<List<UserMediaEntity>> =
        if (mediaType == null) {
            userMediaDao.observeWatchedAll()
        } else {
            userMediaDao.observeWatched(mediaType)
        }

    /**
     * Where the user should resume, from the season they last touched: the lowest numbered hole
     * below their latest viewing, else the episode right after it, rolling into the next season
     * once the known season size is reached.
     */
    private suspend fun resumePoint(
        showId: Long,
        mediaType: String,
        watched: List<EpisodeEntity>,
        lastSeason: Int,
    ): Pair<Int, Int> {
        val inSeason = watched.filter { it.season == lastSeason }
        val seen = inSeason.mapTo(HashSet()) { it.episode }
        val highest = seen.maxOrNull() ?: return lastSeason to 1
        // The canonical count of the season, never the largest `seasonTotal` some row happened
        // to carry: rows written before a season grew would otherwise roll over too early.
        val numbers = seasonNumberingDao.numbers(showId, mediaType, lastSeason).map { it.episode }
        val total = numbers.lastOrNull()
        val hole = numbers.firstOrNull { it !in seen }
            ?: (1..highest).firstOrNull { it !in seen }
        return when {
            hole != null -> lastSeason to hole
            total != null && highest >= total -> lastSeason + 1 to 1
            else -> lastSeason to highest + 1
        }
    }

    private fun now(): Long = System.currentTimeMillis()

    private suspend fun nextFolderSortOrder(parentId: Long?): Int =
        if (parentId == null) {
            listFolderDao.maxRootSortOrder() + 1
        } else {
            listFolderDao.maxSortOrderIn(parentId) + 1
        }

    /** True when [folderId] is [ancestorId] itself or sits somewhere underneath it (cycle guard). */
    private suspend fun isDescendant(folderId: Long, ancestorId: Long): Boolean {
        if (folderId == ancestorId) return true
        val all = listFolderDao.all().associateBy { it.id }
        var cursor = all[folderId]
        var hops = 0
        var found = false
        while (cursor != null && hops <= all.size) {
            if (cursor.parentId == ancestorId) {
                found = true
                break
            }
            cursor = cursor.parentId?.let { all[it] }
            hops++
        }
        return found
    }

    private companion object {
        /** Matches the web's `maxlength="500"` on the review box. */
        const val MAX_REVIEW_LENGTH = 500

        /** The most rows a smart list's snapshot export writes: beyond this a text file is unusable. */
        const val SNAPSHOT_LIMIT = 10_000
    }

    /**
     * Fire-and-forget IMDb enrichment for the visible library rows, without dropping personal
     * updates from the same stream.
     *
     * Enrichment writes the rating back onto `user_media` — the table this very flow observes — so
     * an unguarded trigger on every emission feeds itself: the write invalidates the query, the
     * query re-emits, and the next pass asks again. Measured live, that loop reached eleven
     * thousand requests in a quarter of an hour and exhausted the heap of the debug build, whose
     * HTTP inspector stores every response. Triggering only when the visible row *set* changes
     * keeps that guard while still forwarding every emission (likes, ratings, reviews) to the UI.
     */
    private fun Flow<List<LibraryEntry>>.enrich(): Flow<List<LibraryEntry>> = flow {
        var lastRowSet: List<Pair<Long, String>>? = null
        collect { entries ->
            emit(entries)
            val rowSet = entries.map { it.mediaId to it.mediaType }
            if (rowSet != lastRowSet) {
                lastRowSet = rowSet
                ratingsRepository.enrichLibraryInBackground(entries)
            }
        }
    }

    private data class Counts(val rated: Int, val watched: Int, val watchlist: Int, val liked: Int)
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
