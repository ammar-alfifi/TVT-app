package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toCustomList
import com.alfifi.tvtracker.core.data.mapper.toLibraryEntry
import com.alfifi.tvtracker.core.data.mapper.toLibraryItem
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
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.model.parseLibraryKey
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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
) : LibraryRepository {

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> =
        watchlistSource(mediaType).map { rows -> rows.map { it.toLibraryEntry() } }

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> =
        watchedSource(mediaType).map { rows -> rows.map { it.toLibraryEntry() } }

    override fun observeRated(): Flow<List<LibraryEntry>> =
        userMediaDao.observeRated().map { rows -> rows.map { it.toLibraryEntry() } }

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> =
        episodeDao.observeWatched().map { rows -> rows.map { it.toWatchedEpisode() } }

    override fun observeLists(): Flow<List<CustomList>> =
        customListDao.observeSummaries().map { rows -> rows.map { it.toCustomList() } }

    override fun observeListItems(listId: Long): Flow<List<LibraryItem>> =
        customListDao.observeItems(listId).map { rows -> rows.map { it.toLibraryItem() } }

    override fun observeListIdsFor(mediaId: Long, mediaType: String): Flow<Set<Long>> =
        customListDao.observeListIdsFor(mediaId, mediaType).map { it.toSet() }

    override fun observeStats(): Flow<LibraryStats> = combine(
        userMediaDao.observeRatedCount(),
        userMediaDao.observeWatchedCount(),
        userMediaDao.observeWatchlistCount(),
        userMediaDao.observeLikedCount(),
    ) { rated, watched, watchlist, liked -> Counts(rated, watched, watchlist, liked) }
        .combine(episodeDao.observeWatchedCount()) { counts, episodes -> counts to episodes }
        .combine(episodeDao.observeCompletedSeasonsCount()) { (counts, episodes), seasons ->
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

    override suspend fun addToList(listId: Long, media: MediaSummary) {
        val existing = customListDao.item(listId, media.mediaId, media.mediaType)
        customListDao.upsertItem(
            CustomListItemEntity(
                listId = listId,
                mediaId = media.mediaId,
                mediaType = media.mediaType,
                position = existing?.position ?: (customListDao.maxPosition(listId) + 1),
                titleSnapshot = media.title,
                posterSnapshot = media.posterPath,
                addedAt = existing?.addedAt ?: now(),
            ),
        )
    }

    override suspend fun removeFromList(listId: Long, mediaId: Long, mediaType: String) =
        customListDao.deleteItem(listId, mediaId, mediaType)

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) {
        transactionRunner.run {
            orderedKeys.forEachIndexed { index, key ->
                val parsed = parseLibraryKey(key) ?: return@forEachIndexed
                customListDao.updatePosition(
                    listId = listId,
                    mediaId = parsed.second,
                    mediaType = parsed.first,
                    position = index,
                )
            }
        }
    }

    override suspend fun exportList(listId: Long): CustomListExport? {
        val list = customListDao.get(listId) ?: return null
        return CustomListExport(
            listName = list.name,
            description = list.description,
            items = customListDao.itemsOf(listId).map { it.toLibraryItem() },
            exportedAt = now(),
        )
    }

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

    private data class Counts(val rated: Int, val watched: Int, val watchlist: Int, val liked: Int)
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun duplicateName(name: String): String = "$name (نسخة)"
