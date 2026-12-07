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
 *
 * Two kinds of work are kept apart, because only one of them is worth a loading state:
 * - [enrichUndrawn] fills rows that have nothing to draw (the title is still the key). These are
 *   what [observePendingCount] counts and what the list's progress banner speaks about.
 * - [enrichList] also fills the cards' metadata for rows that are already complete on screen. That
 *   pass is silent: a row with its title and poster is not «loading» to the user.
 */
interface ListEnrichmentRepository {

    /** Resolves one key right now — used by the paste flow so a pasted key shows its real name. */
    suspend fun resolve(ref: ListItemRef): ListItemSnapshot?

    /** Fills up to [limit] pending items of one list; returns how many were filled. */
    suspend fun enrichList(listId: Long, limit: Int = DEFAULT_BATCH): Int

    /**
     * Fills up to [limit] rows that cannot be drawn at all; returns how many were filled.
     *
     * It runs first and in parallel batches: every one of these rows shows a blank card until it
     * lands, so it is the only work the screen may report as progress.
     */
    suspend fun enrichUndrawn(listId: Long, limit: Int = DEFAULT_BATCH): Int

    /** How many rows of the list still have nothing to draw. */
    fun observePendingCount(listId: Long): Flow<Int>

    /**
     * Fills the shared snapshot of up to [limit] rows of a smart list, inside [window].
     *
     * Smart rows are derived from a query, so their enrichment lives in one table per *target*:
     * a work enriched for one list is already complete for every other list that holds it. Only
     * the rows the screen is drawing are asked for — an unanswered network must never queue ten
     * thousand titles — and a row whose device data is complete gets nothing overwritten (D-H).
     */
    suspend fun enrichSmartList(
        listId: Long,
        window: Int,
        limit: Int = DEFAULT_BATCH,
    ): Int

    /** How many rows inside [window] of a smart list still wait for their snapshot. */
    fun observeSmartPendingCount(listId: Long, window: Int): Flow<Int>

    companion object {
        /** Small enough to keep a screen responsive, large enough to make progress. */
        const val DEFAULT_BATCH = 25

        /** Parallel resolutions: enough to hide the round-trips, few enough to stay polite. */
        const val RESOLVE_CONCURRENCY = 6
    }
}
