package com.alfifi.tvtracker.core.data.repository

import androidx.annotation.VisibleForTesting
import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.data.mapper.ListMetaCodec
import com.alfifi.tvtracker.core.data.mapper.SmartListRulesCodec
import com.alfifi.tvtracker.core.data.mapper.toCustomList
import com.alfifi.tvtracker.core.data.mapper.toLibraryEntry
import com.alfifi.tvtracker.core.data.mapper.toListFolder
import com.alfifi.tvtracker.core.data.mapper.toListItem
import com.alfifi.tvtracker.core.data.mapper.toListItemEntity
import com.alfifi.tvtracker.core.data.mapper.toRatedEpisode
import com.alfifi.tvtracker.core.data.mapper.toWatchedEpisode
import com.alfifi.tvtracker.core.data.mapper.webTitleOrEmpty
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.CustomListExclusionDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.dao.SmartListQueryParams
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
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
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import java.util.concurrent.ConcurrentHashMap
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
    private val exclusionDao: CustomListExclusionDao,
    private val listFolderDao: ListFolderDao,
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
    private val contentFilter: ContentFilterSettings,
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
        combine(episodeDao.observeRated(), userMediaDao.observeAllRows()) { episodes, rows ->
            val shows = rows.associateBy { it.mediaId to it.mediaType }
            episodes.map { episode ->
                episode.toRatedEpisode(shows[episode.showId to episode.mediaType])
            }
        }

    override fun observeContinueWatching(): Flow<List<ContinueWatchingShow>> =
        combine(userMediaDao.observeAllRows(), episodeDao.observeWatched()) { rows, episodes ->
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
                    val next = resumePoint(watched, last.season)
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
        combine(userMediaDao.observeAllRows(), episodeDao.observeWatched()) { rows, episodes ->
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
        val episode = episodeDao.get(entry.mediaId, entry.mediaType, season, number) ?: return
        // This editor used to write the date alone. On a row that had lost its flag the result
        // was an episode carrying a viewing date that no counter saw; and a future date leaked
        // into «هذا الشهر». Both rules now match the details screen.
        episodeDao.upsertAll(
            listOf(episode.copy(isWatched = true, watchedAt = watchedAt.coerceAtMost(now()))),
        )
    }

    private suspend fun setTitleLogDate(entry: WatchLogEntry, watchedAt: Long) {
        val row = userMediaDao.get(entry.mediaId, entry.mediaType) ?: return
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

    override suspend fun removeWatchLogEntry(entry: WatchLogEntry) {
        if (entry.isEpisode) removeEpisodeLogEntry(entry) else removeTitleLogEntry(entry)
    }

    private suspend fun removeEpisodeLogEntry(entry: WatchLogEntry) {
        val season = entry.season
        val number = entry.episode
        if (season == null || number == null) return
        val episode = episodeDao.get(entry.mediaId, entry.mediaType, season, number) ?: return
        episodeDao.upsertAll(listOf(episode.copy(isWatched = false, watchedAt = null)))
    }

    private suspend fun removeTitleLogEntry(entry: WatchLogEntry) {
        // One transaction over the series row and its episodes: a back-press cancels the caller's
        // ViewModel scope mid-loop, and committing the series row alone would leave the episodes
        // watched — the log would then show them as fresh entries the user never added.
        transactionRunner.run {
            val row = userMediaDao.get(entry.mediaId, entry.mediaType) ?: return@run
            val watched = if (entry.mediaType == "tv") {
                episodeDao.observeForShow(entry.mediaId).first().filter { it.isWatched }
            } else {
                emptyList()
            }
            userMediaDao.upsert(row.copy(isWatched = false, watchedAt = null, updatedAt = now()))
            episodeDao.upsertAll(watched.map { it.copy(isWatched = false, watchedAt = null) })
        }
    }

    /**
     * The hub's lists, with a smart list's facts filled in.
     *
     * A smart list stores no rows, so `custom_list_items` cannot answer "how many" or "which
     * poster" for it: the count and the tile cover come from the same rule query the list screen
     * runs. The catalog revision makes that re-run when the library or the cache changes, so the
     * number on the tile is never stale and never a placeholder.
     */
    override fun observeLists(): Flow<List<CustomList>> =
        combine(
            customListDao.observeSummaries(),
            contentFilter.hideAdult,
            // Count *emissions*, not the count's value: deleting one row and adding another inside
            // one transaction leaves the number unchanged but still invalidates every preview.
            smartListDao.observeCatalogRevision().scan(0) { epoch, _ -> epoch + 1 },
        ) { summaries, hideAdult, epoch -> Triple(summaries, hideAdult, epoch) }
            .map { (summaries, hideAdult, epoch) ->
                summaries.map { summary ->
                    val list = summary.toCustomList()
                    list.withSmartPreview(hideAdult, list.id, epoch)
                }
            }

    /**
     * A rename, a cover change or any other list-field write re-emits the summaries but cannot
     * change what the rules match. Re-running the two-scan preview query for every smart list on
     * each of those emissions was the cost of editing a name; the epoch only moves on a real data
     * write, on a rules change or on a filter change.
     */
    private suspend fun CustomList.withSmartPreview(
        hideAdult: Boolean,
        listId: Long,
        epoch: Int,
    ): CustomList {
        val rules = rules ?: return this
        val key = SmartPreviewKey(listId, rules, hideAdult, epoch)
        val preview = smartPreviewCache[key] ?: smartListDao.preview(rules.toQuery(hideAdult, listId))
            ?.let { row ->
                SmartListPreview(row.itemCount, row.coverPath).also { smartPreviewCache[key] = it }
            }
        return if (preview == null) {
            this
        } else {
            copy(
                itemCount = preview.itemCount,
                coverImagePath = preview.coverPath?.takeIf(String::isNotBlank) ?: coverImagePath,
            )
        }
    }

    /**
     * The stored rules plus the app-wide filter and the list's own exclusions, in the shape
     * [SmartListSql] binds. [listId] is what a hidden work is keyed by.
     */
    private fun SmartListRules.toQuery(hideAdult: Boolean, listId: Long) = SmartListQueryParams(
        mediaType = mediaType,
        hideAdult = hideAdult,
        yearFrom = yearRange?.first,
        yearTo = yearRange?.last,
        minImdb = minImdbRating,
        minUserRating = minUserRating,
        status = status.code,
        excludedListId = listId,
    )

    override fun observeFolders(): Flow<List<ListFolder>> =
        listFolderDao.observeAll().map { rows -> rows.map { it.toListFolder() } }

    override fun observeListItems(listId: Long): Flow<List<ListItem>> =
        customListDao.observeItems(listId).map { rows -> rows.map { it.toListItem() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSmartListItems(listId: Long, rules: SmartListRules): Flow<List<ListItem>> =
        contentFilter.hideAdult.flatMapLatest { hideAdult ->
            smartListDao.observeMatches(rules.toQuery(hideAdult, listId))
        }.map { rows: List<SmartListItemRow> ->
            rows.mapIndexed { position, row -> row.toListItem(position) }
        }

    override fun observeHiddenSmartItems(listId: Long): Flow<Int> =
        exclusionDao.observeCount(listId)

    override suspend fun hideSmartListItem(listId: Long, mediaType: String, mediaId: Long) =
        exclusionDao.insert(
            CustomListExclusionEntity(
                listId = listId,
                mediaType = mediaType,
                mediaId = mediaId,
                createdAt = System.currentTimeMillis(),
            ),
        )

    override suspend fun restoreSmartListItems(listId: Long) = exclusionDao.clear(listId)

    override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> =
        customListDao.observeListIdsFor(itemKey).map { it.toSet() }

    override fun observeStats(mediaType: String?): Flow<LibraryStats> = combine(
        userMediaDao.observeRatedCount(mediaType),
        userMediaDao.observeWatchedCount(mediaType),
        userMediaDao.observeWatchlistCount(mediaType),
        userMediaDao.observeLikedCount(mediaType),
    ) { rated, watched, watchlist, liked -> Counts(rated, watched, watchlist, liked) }
        .combine(episodeDao.observeWatchedCount(mediaType)) { counts, episodes -> counts to episodes }
        .combine(episodeDao.observeCompletedSeasonsCount(mediaType)) { (counts, episodes), seasons ->
            LibraryStats(
                rated = counts.rated,
                watched = counts.watched,
                watchlist = counts.watchlist,
                liked = counts.liked,
                watchedEpisodes = episodes,
                completedSeasons = seasons,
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
            ),
        )
    }

    override suspend fun createSmartList(
        name: String,
        description: String?,
        rules: SmartListRules,
    ): Long {
        val created = createList(name, description, null)
        customListDao.updateRules(created, SmartListRulesCodec.encode(rules), now())
        return created
    }

    override suspend fun previewSmartList(rules: SmartListRules, listId: Long?): SmartListPreview =
        smartListDao.preview(rules.toQuery(contentFilter.hideAdult.value, listId ?: NO_SMART_LIST_ID))?.let {
            SmartListPreview(it.itemCount, it.coverPath)
        } ?: SmartListPreview(0, null)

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

    override suspend fun updateSmartRules(id: Long, rules: SmartListRules?) =
        customListDao.updateRules(id, SmartListRulesCodec.encode(rules), now())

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

    override suspend fun moveFolder(id: Long, parentId: Long?) {
        // Refuse to re-parent a folder into its own subtree — that would orphan the branch.
        if (parentId != null && isDescendant(folderId = parentId, ancestorId = id)) return
        listFolderDao.moveTo(id, parentId, now())
    }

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
        // The exclusions belong to the list alone: without it they are rows nobody can reach.
        exclusionDao.clear(id)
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
            current.forEachIndexed { index, key -> customListDao.updatePosition(listId, key, index) }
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
            orderedKeys.forEachIndexed { index, key ->
                customListDao.updatePosition(listId, key, index)
            }
        }
    }

    /** Rewrites the positions of a list so they are dense and follow the current order. */
    private suspend fun renumber(listId: Long) {
        customListDao.itemsOf(listId).forEachIndexed { index, row ->
            if (row.position != index) customListDao.updatePosition(listId, row.itemKey, index)
        }
    }

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) {
        transactionRunner.run {
            orderedKeys.forEachIndexed { index, key ->
                customListDao.updatePosition(listId, key, index)
            }
        }
    }

    override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) =
        customListDao.updateItemRating(listId, itemKey, rating)

    override suspend fun setItemImage(listId: Long, itemKey: String, path: String?) =
        customListDao.updateItemImage(listId, itemKey, path)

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
        rating = com.alfifi.tvtracker.core.domain.model.RatingScale.normalize(rating),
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
        return CustomListExport(
            listName = list.name,
            description = list.description,
            items = customListDao.itemsOf(listId).map { it.toListItem() },
            exportedAt = now(),
        )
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
    private fun resumePoint(watched: List<EpisodeEntity>, lastSeason: Int): Pair<Int, Int> {
        val inSeason = watched.filter { it.season == lastSeason }
        val seen = inSeason.mapTo(HashSet()) { it.episode }
        val highest = seen.maxOrNull() ?: return lastSeason to 1
        val total = inSeason.mapNotNull { it.seasonTotal }.maxOrNull()
        val hole = (1..highest).firstOrNull { it !in seen }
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
        while (cursor != null && hops <= all.size) {
            if (cursor.parentId == ancestorId) return true
            cursor = cursor.parentId?.let { all[it] }
            hops++
        }
        return false
    }

    private val smartPreviewCache = SmartPreviewCache()

    private companion object {
        /** Matches the web's `maxlength="500"` on the review box. */
        const val MAX_REVIEW_LENGTH = 500

        /** A new list has no exclusions yet, so no row can be keyed to this id. */
        const val NO_SMART_LIST_ID = -1L
    }

    /**
     * Fire-and-forget IMDb enrichment for the visible library rows.
     *
     * Keyed by *which rows* are visible, never by the emission. Enrichment writes the rating back
     * onto `user_media` — the table this very flow observes — so an unguarded `onEach` feeds itself:
     * the write invalidates the query, the query re-emits, and the next pass asks again. Measured
     * live, that loop reached eleven thousand requests in a quarter of an hour and exhausted the
     * heap of the debug build, whose HTTP inspector stores every response.
     */
    private fun Flow<List<LibraryEntry>>.enrich(): Flow<List<LibraryEntry>> =
        distinctUntilChangedBy { entries -> entries.map { it.mediaId to it.mediaType } }
            .onEach { entries -> ratingsRepository.enrichLibraryInBackground(entries) }

    private data class Counts(val rated: Int, val watched: Int, val watchlist: Int, val liked: Int)
}

/** A cached tile preview is only valid for the exact rules, filter and data epoch that produced it. */
internal data class SmartPreviewKey(
    val listId: Long,
    val rules: SmartListRules,
    val hideAdult: Boolean,
    val epoch: Int,
)

/**
 * The hub's tile previews for one catalog epoch.
 *
 * An epoch is a count of the tables the rules read, so it moves on every library or catalog write.
 * Keeping the entries of past epochs was an unbounded cache — one entry per smart list per write,
 * for the life of the process (`RatingsRepositoryImpl.shardMemory` is the bounded precedent).
 * A new epoch therefore starts an empty map, and [size] is asserted by the regression test.
 */
internal class SmartPreviewCache {

    private val entries = ConcurrentHashMap<SmartPreviewKey, SmartListPreview>()

    @Volatile
    private var epoch: Int? = null

    operator fun get(key: SmartPreviewKey): SmartListPreview? {
        if (!accepts(key)) return null
        return entries[key]
    }

    operator fun set(key: SmartPreviewKey, value: SmartListPreview) {
        if (!accepts(key)) return
        entries[key] = value
    }

    /** Entries currently retained — never more than the smart lists of one epoch. */
    @get:VisibleForTesting
    val size: Int get() = entries.size

    /**
     * Whether [key] belongs to the current epoch, dropping the entries of a past one.
     *
     * Two writers can race (a preview computed before a library write lands after it). Letting the
     * older one clear and re-stamp the map would throw away the newer epoch's entries and then
     * clear them again on the next access; the older key is simply refused instead, because the
     * epoch is part of the key.
     */
    private fun accepts(key: SmartPreviewKey): Boolean {
        val current = epoch
        val stale = current != null && key.epoch < current
        if (current != key.epoch && !stale) {
            entries.clear()
            epoch = key.epoch
        }
        return !stale
    }
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
