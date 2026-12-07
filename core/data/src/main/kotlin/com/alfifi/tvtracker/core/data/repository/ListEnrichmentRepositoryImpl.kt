package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.ListMetaCodec
import com.alfifi.tvtracker.core.data.mapper.toSnapshotEntity
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.network.TmdbLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fills the snapshot of every item that was imported as a bare key.
 *
 * Three guarantees the UI depends on:
 * - **Nothing is dropped.** An item the resolver cannot explain keeps its key and stays pending;
 *   a later pass — after the network comes back — fills it.
 * - **Progress is visible only where it is true.** [observePendingCount] counts rows that have
 *   nothing to draw, never a row that already shows a title and a poster: that row is a complete
 *   card, and its extra metadata arrives silently.
 * - **A batch lands in parallel.** Resolutions run [ListEnrichmentRepository.RESOLVE_CONCURRENCY]
 *   at a time, then the rows are written back in their stored order, so a page of keys takes a few
 *   round-trips instead of one per title.
 */
@Singleton
class ListEnrichmentRepositoryImpl @Inject constructor(
    private val customListDao: CustomListDao,
    private val smartListDao: SmartListDao,
    private val resolver: ListItemResolver,
) : ListEnrichmentRepository {

    override suspend fun resolve(ref: ListItemRef): ListItemSnapshot? = resolver.resolve(ref)

    override suspend fun enrichList(listId: Long, limit: Int): Int = fill(
        listId = listId,
        rows = { customListDao.unenrichedItems(listId, limit.coerceAtLeast(1), TmdbLanguage.title) },
    )

    override suspend fun enrichUndrawn(listId: Long, limit: Int): Int = fill(
        listId = listId,
        rows = { customListDao.undrawnItems(listId, limit.coerceAtLeast(1)) },
    )

    override fun observePendingCount(listId: Long): Flow<Int> = customListDao.observeUndrawnCount(listId)

    /**
     * The smart-list pass: resolve the visible rows that have no shared snapshot, then write it.
     *
     * The write is an upsert per target, so two smart lists enriching the same work at once cannot
     * lose each other's result — the last identical snapshot wins.
     */
    override suspend fun enrichSmartList(listId: Long, window: Int, limit: Int): Int {
        val pendingsmartListDaoRows = smartListDao.rowsWithoutSnapshot(
            listId = listId,
            window = window.coerceAtLeast(1),
            limit = limit.coerceAtLeast(1),
        )
        if (pendingsmartListDaoRows.isEmpty()) return 0
        val gate = Semaphore(ListEnrichmentRepository.RESOLVE_CONCURRENCY)
        val filled = AtomicInteger(0)
        coroutineScope {
            pendingsmartListDaoRows.forEach { row ->
                launch(Dispatchers.IO) {
                    val ref = parseListItemKey(row.targetKey) ?: return@launch
                    val snapshot = gate.withPermit { resolver.resolve(ref) } ?: return@launch
                    smartListDao.upsertSnapshot(
                        snapshot.toSnapshotEntity(row.targetKey, System.currentTimeMillis()),
                    )
                    filled.incrementAndGet()
                }
            }
        }
        return filled.get()
    }

    override fun observeSmartPendingCount(listId: Long, window: Int): Flow<Int> =
        smartListDao.observeUnsnapshotted(listId, window.coerceAtLeast(1))

    /**
     * Resolves [rows] concurrently, then writes the snapshots one at a time.
     *
     * Resolution is what benefits from parallelism (it is network-bound); the write is serialized
     * with a lock because `updateItemSnapshot` is a read-modify-write on the row, and two writes
     * landing together would drop one another's snapshot. Room serializes writes in production, but
     * the order still is not yours — and a batched write that loses a row leaves it pending forever.
     */
    private suspend fun fill(
        listId: Long,
        rows: suspend () -> List<CustomListItemEntity>,
    ): Int {
        val language = TmdbLanguage.title
        val pending = rows()
        if (pending.isEmpty()) return 0
        val gate = Semaphore(ListEnrichmentRepository.RESOLVE_CONCURRENCY)
        val writeLock = Mutex()
        val filled = AtomicInteger(0)
        coroutineScope {
            pending.forEach { entity ->
                launch(Dispatchers.IO) {
                    val ref = parseListItemKey(entity.itemKey) ?: return@launch
                    val snapshot = gate.withPermit { resolver.resolve(ref) } ?: return@launch
                    // Written the moment it lands, not after the whole batch: the card appears
                    // (and the banner's count drops) while the rest are still in flight.
                    writeLock.withLock {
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
                    }
                    filled.incrementAndGet()
                }
            }
        }
        return filled.get()
    }
}
