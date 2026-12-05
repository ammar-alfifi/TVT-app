package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import kotlinx.coroutines.flow.Flow

/**
 * The smart-list-only surface: a definition and the live result of evaluating it.
 *
 * Name, description, folder, cover, view mode and deletion belong to [LibraryRepository], so there
 * is one writer for a list row. This contract adds the definition, its exceptions and its results.
 */
interface SmartListRepository {

    /** The definition of one list, including the "needs repair" state of a bad migration. */
    fun observeKind(listId: Long): Flow<CustomListKind?>

    /** Every definition, so the library hub can fill counts and covers in one read. */
    fun observeKinds(): Flow<Map<Long, CustomListKind>>

    /** The understood part of a definition that needs repair, for a pre-filled editor. */
    suspend fun draft(listId: Long): SmartListDefinition?

    /**
     * One page of a list's results, its total count and its automatic cover from the same query.
     * The content filter is a read policy applied here, never part of the stored definition.
     */
    fun observePage(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort = SmartListSort.RELEVANCE,
        offset: Int = 0,
        limit: Int = DEFAULT_PAGE_SIZE,
    ): Flow<SmartListPage>

    /** The count and cover for a definition not yet saved, or for a list being edited. */
    suspend fun preview(definition: SmartListDefinition, listId: Long?): SmartListPreview

    /**
     * Creates the list row and its definition in one transaction. Only the definition part is
     * owned here; the row's other fields follow the library contract.
     */
    suspend fun create(name: String, description: String?, definition: SmartListDefinition): Long

    /** Replaces a valid definition; a definition that fails validation is rejected. */
    suspend fun updateDefinition(listId: Long, definition: SmartListDefinition)

    /**
     * Restores a definition (and its exceptions) coming back from a payload.
     *
     * Unlike [updateDefinition] this accepts a payload the current build does not understand: such a
     * definition keeps its bytes, is marked «تحتاج إصلاح» and is never replaced by an invented one.
     * The exceptions are replaced, not merged — the payload is the state of that list.
     */
    suspend fun restoreDefinition(listId: Long, payload: String, hidden: List<SmartListTarget>)

    /** The exceptions of one list, identified by the full work or episode identity. */
    fun observeHiddenTargets(listId: Long): Flow<List<SmartListTarget>>

    suspend fun hide(listId: Long, target: SmartListTarget)

    /** Brings one hidden work or episode back, leaving every other exception in place. */
    suspend fun unhide(listId: Long, target: SmartListTarget)

    /** Restores every exception of the list without changing its definition. */
    suspend fun restore(listId: Long)

    companion object {
        const val DEFAULT_PAGE_SIZE = 200
    }
}
