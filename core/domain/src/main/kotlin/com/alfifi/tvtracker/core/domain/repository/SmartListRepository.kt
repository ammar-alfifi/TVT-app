package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import kotlinx.coroutines.flow.Flow

/** What one catalog fetch did, said plainly so the screen can show it without guessing. */
sealed interface SmartListCatalogResult {

    /** [added] works were stored; [endReached] means TMDB has nothing after this page. */
    data class Stored(val added: Int, val endReached: Boolean) : SmartListCatalogResult

    /** The rules cannot be fetched (episodes, or a rule only the device knows). */
    data object Unsupported : SmartListCatalogResult

    /** The network did not answer: what the device already holds is still shown. */
    data object Failed : SmartListCatalogResult
}

/**
 * The smart-list-only surface: a definition and the live result of evaluating it.
 *
 * Name, description, folder, cover, view mode and deletion belong to [LibraryRepository], so there
 * is one writer for a list row. This contract adds the definition, its exceptions and its results.
 *
 * One method per concept of the same store (definition, exceptions, page, preview, catalog); the
 * screen is the only caller, and splitting this interface would only move the list somewhere else.
 */
@Suppress("TooManyFunctions")
interface SmartListRepository {

    /** The definition of one list, including the "needs repair" state of a bad migration. */
    fun observeKind(listId: Long): Flow<CustomListKind?>

    /** Every definition, so the library hub can fill counts and covers in one read. */
    fun observeKinds(): Flow<Map<Long, CustomListKind>>

    /** The understood part of a definition that needs repair, for a pre-filled editor. */
    suspend fun draft(listId: Long): SmartListDefinition?

    /**
     * One page of a list's **materialised** results, with its total count and automatic cover.
     *
     * The row read is an indexed range over `smart_list_results` in the list's saved order; the
     * plan itself is only evaluated by the refresh that fills that table. The content filter is a
     * read policy applied here, never part of the stored definition.
     */
    fun observePage(
        listId: Long,
        offset: Int = 0,
        limit: Int = DEFAULT_PAGE_SIZE,
        /**
         * A search over **all** of the list's results, not the window on screen. The query is
         * folded with [com.alfifi.tvtracker.core.domain.format.foldForSearch] before it is compared,
         * so «افلام» finds «أفلام». Blank means "the whole list".
         */
        query: String = "",
    ): Flow<SmartListPage>

    /**
     * The materialised counts and cover of one list, after refreshing it when it is stale.
     *
     * The hub and `currentList` read this instead of evaluating the plan per list: one row per
     * list, never an N-list scan of the catalog.
     */
    suspend fun stats(listId: Long): SmartListStats?

    /**
     * Every smart list's counts and cover in one read, after a freshness pass over all of them.
     * Emits again whenever a write makes the derived tables stale.
     */
    fun observeStats(): Flow<Map<Long, SmartListStats>>

    /** The count and cover for a definition not yet saved, or for a list being edited. */
    suspend fun preview(
        definition: SmartListDefinition,
        listId: Long?,
        /**
         * The list's saved order. The automatic cover must be the first row the screen draws:
         * a name-ordered list whose tile shows its best-rated work is two different lists.
         */
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): SmartListPreview

    /**
     * Creates the list row and its definition in one transaction. Only the definition part is
     * owned here; the row's other fields follow the library contract.
     */
    suspend fun create(
        name: String,
        description: String?,
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): Long

    /** Replaces a valid definition; a definition that fails validation is rejected. */
    suspend fun updateDefinition(listId: Long, definition: SmartListDefinition)

    /** Renames the list row and replaces its definition in one transaction. */
    suspend fun updateListAndDefinition(
        listId: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    )

    /**
     * Restores a definition (and its exceptions) coming back from a payload.
     *
     * Unlike [updateDefinition] this accepts a payload the current build does not understand: such a
     * definition keeps its bytes, is marked «تحتاج إصلاح» and is never replaced by an invented one.
     * The exceptions are replaced, not merged — the payload is the state of that list.
     */
    suspend fun restoreDefinition(listId: Long, payload: String, hidden: List<SmartListTarget>)

    /** The exceptions of one list, identified by the full work or episode identity. */
    fun observeHiddenTargets(listId: Long): Flow<List<SmartListHiddenTarget>>

    /**
     * Pushes [target] out of the list, keeping a local display snapshot ([title]/[imagePath])
     * captured at tap time so «المخفي» can name the row without a network or catalog lookup.
     */
    suspend fun hide(
        listId: Long,
        target: SmartListTarget,
        title: String? = null,
        imagePath: String? = null,
    )

    /** Brings one hidden work or episode back, leaving every other exception in place. */
    suspend fun unhide(listId: Long, target: SmartListTarget)

    /** Restores every exception of the list without changing its definition. */
    suspend fun restore(listId: Long)

    /**
     * True when TMDB can add works to this definition: everything but episodes and the rules only
     * the device knows (my rating, watchlist, liked, watched).
     */
    fun supportsCatalog(definition: SmartListDefinition): Boolean

    /**
     * Fetches one page of candidates **in the list's own order** into the local catalog.
     *
     * The rules are applied by the ordinary query afterwards, never here, and a failure leaves the
     * local results untouched. The page must be the one the screen shows, otherwise «تحميل المزيد»
     * adds rows the top of the list would never display.
     */
    suspend fun fetchCatalogPage(
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): SmartListCatalogResult

    companion object {
        const val DEFAULT_PAGE_SIZE = 200
    }
}
