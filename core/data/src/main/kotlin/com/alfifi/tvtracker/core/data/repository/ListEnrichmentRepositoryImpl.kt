package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.ListMetaCodec
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.network.TmdbLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fills the snapshot of every item that was imported as a bare key.
 *
 * Two guarantees the UI depends on:
 * - **Nothing is dropped.** An item the resolver cannot explain keeps its key and stays pending;
 *   a later pass — after the network comes back — fills it.
 * - **Progress is visible.** [observePendingCount] drives the "loading details…" banner, and the
 *   work arrives in small batches so opening a list is never blocked by a hundred requests.
 */
@Singleton
class ListEnrichmentRepositoryImpl @Inject constructor(
    private val customListDao: CustomListDao,
    private val resolver: ListItemResolver,
) : ListEnrichmentRepository {

    override suspend fun resolve(ref: com.alfifi.tvtracker.core.domain.model.ListItemRef) =
        resolver.resolve(ref)

    override suspend fun enrichList(listId: Long, limit: Int): Int {
        val language = TmdbLanguage.title
        val pending = customListDao.unenrichedItems(listId, limit.coerceAtLeast(1), language)
        var filled = 0
        pending.forEach { entity ->
            val ref = parseListItemKey(entity.itemKey) ?: return@forEach
            val snapshot = resolver.resolve(ref) ?: return@forEach
            customListDao.updateItemSnapshot(
                listId = listId,
                itemKey = entity.itemKey,
                title = snapshot.title,
                subtitle = snapshot.subtitle,
                workTitle = snapshot.workTitle,
                imagePath = snapshot.imagePath,
                imageKind = snapshot.imageKind.name,
                metaJson = ListMetaCodec.encode(snapshot.meta),
                titleLang = language,
            )
            filled++
        }
        return filled
    }

    override fun observePendingCount(listId: Long): Flow<Int> = flow {
        emitAll(customListDao.observeUnenrichedCount(listId, TmdbLanguage.title))
    }
}
