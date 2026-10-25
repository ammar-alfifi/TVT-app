package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import kotlinx.coroutines.flow.Flow

/**
 * Fills the snapshots of items that arrived without one — the web's lists, whose payload carries
 * keys and nothing else.
 *
 * The work is resumable and bounded on purpose: an import can leave hundreds of keys pending, so
 * the UI asks for a slice at a time, shows the remaining count, and nothing is ever dropped while
 * it waits. An item that cannot be resolved keeps its `itemKey` as its title (the explicit pending
 * marker) and is retried on the next pass.
 */
interface ListEnrichmentRepository {

    /** Resolves one key right now — used by the paste flow so a pasted key shows its real name. */
    suspend fun resolve(ref: ListItemRef): ListItemSnapshot?

    /** Fills up to [limit] pending items of one list; returns how many were filled. */
    suspend fun enrichList(listId: Long, limit: Int = DEFAULT_BATCH): Int

    /** How many items of the list still wait for their snapshot. */
    fun observePendingCount(listId: Long): Flow<Int>

    companion object {
        /** Small enough to keep a screen responsive, large enough to make progress. */
        const val DEFAULT_BATCH = 25
    }
}
