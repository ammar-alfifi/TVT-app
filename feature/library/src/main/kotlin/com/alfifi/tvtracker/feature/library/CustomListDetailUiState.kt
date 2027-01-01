package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.feature.library.ui.filterByQuery

/** State of one custom list screen: its metadata, its ordered items and the pending export. */
data class CustomListDetailUiState(
    val listId: Long = 0L,
    val loading: Boolean = true,
    val list: CustomList? = null,
    val items: List<ListItem> = emptyList(),
    /**
     * True once the items flow has delivered its first value.
     *
     * The list's metadata and its rows come from two different reads, so for a frame the screen
     * knows the list but not whether it is empty — long enough to paint «هذه القائمة فارغة» over a
     * full list. This flag lets the screen wait for the rows instead of guessing.
     */
    val itemsLoaded: Boolean = false,
    /** The list being shared, or null while no share dialog is open. */
    val shareListName: String? = null,
    /** The stable id the share token keys on, so renaming never breaks the link. */
    val shareListId: String? = null,
    /** The live cloud link revealing only this list, once it is minted. */
    val shareLiveLink: String? = null,
    /** True while the link is being minted, so the dialog can say it is working. */
    val sharePending: Boolean = false,
    /** True while the live link is being revoked. */
    val shareRevoking: Boolean = false,
    /** True after the link was revoked successfully; the dialog confirms it instead of failing. */
    val shareRevoked: Boolean = false,
    /** True when minting or revoking failed; the dialog says so and keeps the link for retry. */
    val shareFailed: Boolean = false,
    /** Items whose snapshot is still being fetched (imported keys); drives the banner. */
    val pendingEnrichment: Int = 0,
    /** The rating sheet's target, or null when closed. */
    val ratingTarget: ListItem? = null,
    /** The list row or its items could not be read; offer a retry rather than an empty screen. */
    val loadError: Boolean = false,
    /** The names of the user's lists, so «من قائمة» reads as a name and not as an id. */
    val listNames: Map<Long, String> = emptyMap(),
    /**
     * The title of the show a «حلقات مسلسل بعينه» rule names.
     *
     * Read once per list from the top of its own snapshot, not from the rows on screen: a search
     * or an empty window must not turn a named show back into «مسلسل محدّد» (F5).
     */
    val showTitle: String? = null,
    /** The items the user picked in the selection mode. */
    val selectedKeys: Set<String> = emptySet(),
    /** True while the screen is in the multi-select mode. */
    val selectionMode: Boolean = false,
    /** True while the rows are in the explicit reorder mode (drag handles shown). */
    val reorderMode: Boolean = false,
    /** A removal the user can still undo; null when there is nothing to undo. */
    val pendingUndo: PendingUndo? = null,
    /** One write the screen must announce, because its failure or success is not visible otherwise. */
    val feedback: CustomListFeedback? = null,
    /**
     * How many rows a smart list's query returns. It grows by one page instead of paginating with
     * an offset: the order is total and tie-broken by identity, so a wider window can only add rows
     * — never repeat or skip one.
     */
    val pageLimit: Int = SMART_PAGE_SIZE,
    /** Every work the list matches, which may be more than the rows shown. */
    val totalCount: Int = 0,
    /** True while the list holds more matches than the page on screen. */
    val canLoadMore: Boolean = false,
    /**
     * The search of this screen *in the list's own rows*, not in the window drawn.
     *
     * It lives in the state (not in a composable) because a smart list searches in SQL over every
     * result it holds; a manual list still filters in memory with the same fold.
     */
    val query: String = "",
    /** The catalog fetch behind the rules; [CatalogState.UNSUPPORTED] for a plain list. */
    val catalogState: CatalogState = CatalogState.UNSUPPORTED,
    /**
     * True while a catalog fetch that added rows waits for the refreshed page/stats emission.
     * Keeps the header on «جارٍ حساب عدد العناصر» instead of flashing the old exact count.
     */
    val catalogCountPending: Boolean = false,
    /**
     * The works and episodes the user hid from this smart list, in key order; empty for a plain
     * list. The screen lists them, so one can come back without restoring all of them.
     */
    val hidden: List<SmartListHiddenTarget> = emptyList(),
) {
    /** The list row is missing after loading finished — it was deleted elsewhere. */
    val missing: Boolean get() = !loading && list == null && !loadError

    /** How the list's items are ordered. */
    val sortMode: ListSortMode get() = list?.sortMode ?: ListSortMode.MANUAL

    /** A valid saved definition, or null for a manual list and a definition that needs repair. */
    val smartDefinition: SmartListDefinition?
        get() = (list?.kind as? CustomListKind.Smart)?.definition

    /** A migrated definition the reader could not understand; the screen offers the editor. */
    val needsRepair: Boolean get() = list?.kind is CustomListKind.NeedsRepair

    /** Which kind of item the list shows. */
    val typeFilter: ListTypeFilter get() = list?.typeFilter ?: ListTypeFilter.ALL

    /** True while a search is narrowing the rows. */
    val searching: Boolean get() = query.isNotBlank()

    /** True while the header should show the provisional calculating count, not a stale total. */
    val catalogCountCalculating: Boolean
        get() = smartDefinition != null && !searching &&
            (catalogState == CatalogState.LOADING || catalogCountPending)

    /** The rows the screen draws: a smart list's search already happened in its query. */
    val shownItems: List<ListItem> by lazy(LazyThreadSafetyMode.NONE) {
        if (smartDefinition != null) visibleItems else visibleItems.filterByQuery(query)
    }

    /** How many works the user hid from this list. */
    val hiddenCount: Int get() = hidden.size

    /** How many items are picked. */
    val selectedCount: Int get() = selectedKeys.size

    /** True when the list is not in the user's own order, so dragging would be meaningless. */
    val isManualOrder: Boolean get() = sortMode == ListSortMode.MANUAL

    /**
     * The items the screen shows. A smart list's rows are already the answer to its rules: applying
     * a saved type filter on top could paint «لا شيء يطابق الشروط» while the tile counts the works,
     * so its query order and full result set are used as they arrived.
     *
     * Built lazily once per state instance: every input is a constructor val, so the screen's
     * repeated reads (and its `remember` keys over them) reuse one filter/sort instead of redoing
     * it per recomposition.
     */
    val visibleItems: List<ListItem> by lazy(LazyThreadSafetyMode.NONE) {
        if (smartDefinition != null) {
            items
        } else {
            items.applyListView(sortMode, typeFilter)
        }
    }

    /**
     * How many seasons the **whole** list holds, not just the page on screen.
     *
     * The page is a window: counting it made «450 عنصراً · 12 حلقة» claim that twelve was the total
     * when it was only the first two hundred rows. When every row of the unfiltered window is of
     * the counted kind, the window's own count *is* the total, so the total is the honest number.
     */
    val seasonCount: Int get() = countOfKind(ListItemType.SEASON)

    /** See [seasonCount]: episodes are counted the same way. */
    val episodeCount: Int get() = countOfKind(ListItemType.EPISODE)

    private fun countOfKind(kind: ListItemType): Int {
        val inWindow = items.count { it.itemType == kind }
        val wholeListIsThisKind = typeFilter == ListTypeFilter.ALL &&
            items.isNotEmpty() &&
            inWindow == items.size
        return if (wholeListIsThisKind) totalCount else inWindow
    }
}

/** One page of a smart list's results, as the plan's default. */
const val SMART_PAGE_SIZE = 200

/**
 * Up to this many results a smart list is read whole, exactly like a manual list (ع5): the read is
 * one indexed range, so a 450-work list draws all of it and never shows «تحميل المزيد».
 */
const val SMART_LIST_ALL_LIMIT = 10_000

/**
 * Where a smart list's catalog fetch stands.
 *
 * [Idle] also means "a page was fetched and TMDB has more"; [End] means the rules matched everything
 * TMDB could offer. Only [Failed] is worth a line on screen, and it never hides the local rows.
 */
enum class CatalogState { IDLE, LOADING, END, FAILED, UNSUPPORTED }

/**
 * A removal the user can still undo.
 *
 * The id changes with every removal, so the screen can tell two removals apart and show one
 * snackbar per removal instead of stacking them.
 */
data class PendingUndo(val id: Long, val count: Int)

/**
 * One snackbar message about a write on this screen.
 *
 * A failure is a state rather than an event, so it survives until the snackbar has actually shown
 * it — the same contract as the pinned list's feedback.
 */
sealed interface CustomListFeedback {

    /** A write failed; the screen keeps the values it had before the failed attempt. */
    data object WriteFailed : CustomListFeedback
}
