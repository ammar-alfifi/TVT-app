package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity

/**
 * The new order of a list, written in one batched upsert instead of one `UPDATE` per row.
 *
 * A drag on a 300-item list used to issue 300 `updatePosition` statements inside the transaction,
 * and the import wrote `N` more while restoring a payload. The rows are already read by the caller,
 * so the changed ones travel as a single `INSERT OR REPLACE` batch — the table is keyed by
 * `(listId, itemKey)`, so a replace is an update — and a row already sitting at its index is not
 * written at all.
 *
 * [orderedKeys] gives the position of every key it names; a key it does not name keeps its current
 * position (a caller reordering two rows must not move the other 298).
 *
 * The caller owns the transaction: a batch outside one invalidates the list's stream per chunk
 * instead of once.
 */
internal suspend fun CustomListDao.writePositions(listId: Long, orderedKeys: List<String>) =
    writePositions(orderedKeys, itemsOf(listId))

/** The same batch for a caller that has already read the list's rows. */
internal suspend fun CustomListDao.writePositions(
    orderedKeys: List<String>,
    rows: List<CustomListItemEntity>,
) {
    if (orderedKeys.isEmpty()) return
    val order = orderedKeys.withIndex().associate { (index, key) -> key to index }
    val moved = rows.mapNotNull { row ->
        val target = order[row.itemKey] ?: return@mapNotNull null
        row.copy(position = target).takeIf { target != row.position }
    }
    if (moved.isNotEmpty()) insertItems(moved)
}
