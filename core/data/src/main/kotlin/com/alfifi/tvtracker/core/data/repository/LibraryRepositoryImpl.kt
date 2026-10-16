package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toCustomList
import com.alfifi.tvtracker.core.data.mapper.toLibraryEntry
import com.alfifi.tvtracker.core.data.mapper.toListItem
import com.alfifi.tvtracker.core.data.mapper.toWatchedEpisode
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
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

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> =
        episodeDao.observeWatched().map { rows -> rows.map { it.toWatchedEpisode() } }

    override fun observeLists(): Flow<List<CustomList>> =
        customListDao.observeSummaries().map { rows -> rows.map { it.toCustomList() } }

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

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long =
        customListDao.upsertList(
            CustomListEntity(
                name = name.trim(),
                description = description.cleaned(),
                coverUrl = coverUrl.cleaned(),
                createdAt = now(),
                sortOrder = customListDao.maxSortOrder() + 1,
            ),
        )

    override suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?) =
        customListDao.updateListFields(id, name.trim(), description.cleaned(), coverUrl.cleaned())

    override suspend fun updateListFields(id: Long, fields: Set<ListField>) =
        customListDao.updateFieldsConfig(id, ListField.serialize(fields))

    override suspend fun deleteList(id: Long) = transactionRunner.run {
        customListDao.deleteItemsOfList(id)
        customListDao.deleteList(id)
    }

    override suspend fun duplicateList(id: Long): Long? {
        val source = customListDao.get(id) ?: return null
        val items = customListDao.itemsOf(id)
        val created = mutableListOf<Long>()
        transactionRunner.run {
            val newId = customListDao.upsertList(
                source.copy(
                    id = 0,
                    name = duplicateName(source.name),
                    createdAt = now(),
                    sortOrder = customListDao.maxSortOrder() + 1,
                ),
            )
            created += newId
            if (items.isNotEmpty()) {
                customListDao.insertItems(items.map { it.copy(listId = newId, addedAt = now()) })
            }
        }
        return created.firstOrNull()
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

    private fun now(): Long = System.currentTimeMillis()

    /** Fire-and-forget IMDb enrichment for the visible library rows. */
    private fun Flow<List<LibraryEntry>>.enrich(): Flow<List<LibraryEntry>> = onEach { entries ->
        ratingsRepository.enrichLibraryInBackground(entries)
    }

    private data class Counts(val rated: Int, val watched: Int, val watchlist: Int, val liked: Int)
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun duplicateName(name: String): String = "$name (نسخة)"
