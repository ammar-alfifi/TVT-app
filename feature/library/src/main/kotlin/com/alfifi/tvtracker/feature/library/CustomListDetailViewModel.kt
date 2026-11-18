package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.extension.moved
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A personal write on a custom list, reported to the screen so it can offer «تراجع». */
sealed interface CustomListWriteEvent {

    /** A row's sheet was saved; the undo restores the four values it replaced, nulls included. */
    data class PersonalSaved(
        val previousRating: Double?,
        val previousLiked: Boolean,
        val previousReview: String?,
        val previousWatchedDate: Long?,
    ) : CustomListWriteEvent

    /** A row's like was flipped; the undo restores [previousLiked]. */
    data class LikeSaved(val previousLiked: Boolean) : CustomListWriteEvent

    /** An item's own rating was saved; it is a single column, so there is nothing to undo. */
    data object RatingSaved : CustomListWriteEvent
}

/**
 * Custom-list state holder. Reordering is applied optimistically to the in-memory list and then
 * persisted, so the UI never waits on the database round-trip.
 *
 * The screen also owns the two modes that make a list a working surface rather than a gallery:
 * the multi-select mode (with its undo) and the explicit reorder mode of the rows.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one coherent screen: list view, selection, undo, reorder and export.
class CustomListDetailViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val enrichment: ListEnrichmentRepository,
    private val webExport: WebExportRepository,
    private val details: DetailsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomListDetailUiState())
    val uiState: StateFlow<CustomListDetailUiState> = _uiState.asStateFlow()

    private val _writeEvents = MutableSharedFlow<CustomListWriteEvent>(extraBufferCapacity = 1)
    val writeEvents: SharedFlow<CustomListWriteEvent> = _writeEvents.asSharedFlow()

    private var loadJob: Job? = null

    /** The sheet values a row had before the last save, kept for the snackbar's undo. */
    private var lastPersonal: PreviousPersonal? = null

    /** The like a row had before the last flip, kept for the snackbar's undo. */
    private var lastLike: PreviousLike? = null

    /** The rows a removal took out, kept until the user undoes it or the window closes. */
    private var removedItems: List<ListItem> = emptyList()

    /** Counts the removals, so every one of them gets its own snackbar. */
    private var undoCounter = 0L

    /** The series backdrop behind every season row, resolved once per show from the details cache. */
    private val seasonBackdrops = mutableMapOf<Long, String?>()

    /** Idempotent: re-entering the same list keeps the existing collectors. */
    fun load(listId: Long) {
        if (loadJob != null && _uiState.value.listId == listId) return
        loadJob?.cancel()
        // Nothing of the previous list may survive: its undo payload would otherwise be restored
        // into this one, and its selection and reorder picks would point at rows that are not here.
        removedItems = emptyList()
        // A snackbar from the previous list must never undo a write on the new one.
        lastPersonal = null
        lastLike = null
        _uiState.value = CustomListDetailUiState(listId = listId, loading = true)
        loadJob = viewModelScope.launch {
            // One collector keeps the screen's header in step with *every* list-field write,
            // including the view mode and the sort label. The row collector below is keyed only
            // by fields that can change the rows, so a rename cannot cancel it mid-query.
            launch {
                repository.observeLists()
                    .map { lists -> lists.firstOrNull { list -> list.id == listId } }
                    .distinctUntilChanged()
                    .catch { fail(it) }
                    .collect { list ->
                        _uiState.update { state -> state.copy(list = list, loading = false) }
                    }
            }
            launch {
                repository.observeLists()
                    .map { lists -> lists.firstOrNull { list -> list.id == listId } }
                    .map { list ->
                        list?.let { Triple(it.rules, it.sortMode, it.typeFilter) } to list
                    }
                    .distinctUntilChanged { old, new -> old.first == new.first }
                    .catch { fail(it) }
                    .collectLatest { (_, list) -> collectItems(list) }
            }
            launch {
                repository.observeHiddenSmartItems(listId)
                    .catch { fail(it) }
                    .collect { hidden -> _uiState.update { it.copy(hiddenCount = hidden) } }
            }
            launch {
                enrichment.observePendingCount(listId)
                    .catch { fail(it) }
                    .collect { pending -> _uiState.update { it.copy(pendingEnrichment = pending) } }
            }
            // Imported lists arrive as keys. Two passes, because only one of them is «loading»:
            // first the rows with nothing to draw — the banner's own count — until none is left,
            // then one silent pass that fills the cards' metadata for rows already on screen.
            launch {
                // A smart list stores no rows, so there is nothing to enrich for it.
                while (_uiState.value.list?.isSmart != true && enrichment.enrichUndrawn(listId) > 0) {
                    // The rows themselves arrive through the flow as each batch is written.
                }
                if (_uiState.value.list?.isSmart != true) enrichment.enrichList(listId)
            }
        }
    }

    /**
     * Streams the list's rows: a smart list's are computed from its rules, a plain list's are the
     * stored `custom_list_items`. Season backdrops only apply to stored rows (a smart list holds
     * movies and series), so the smart branch maps straight to the screen.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun collectItems(list: CustomList?) {
        val rules = list?.rules
        if (rules != null) {
            repository.observeSmartListItems(_uiState.value.listId, rules)
                .catch { fail(it) }
                .collect { items -> _uiState.update { it.copy(items = items, itemsLoaded = true) } }
            return
        }
        repository.observeListItems(_uiState.value.listId)
            .map { items -> items.withSeasonBackdrops() }
            .catch { fail(it) }
            .collect { items -> _uiState.update { it.copy(items = items, itemsLoaded = true) } }
    }

    /** A smart list's rows are a query, never a table: every row-editing action is a no-op. */
    private val isSmart: Boolean
        get() = _uiState.value.list?.isSmart == true

    /** Retries after a read failure; the previous collectors are replaced. */
    fun refresh() {
        val listId = _uiState.value.listId
        loadJob?.cancel()
        loadJob = null
        load(listId)
    }

    /**
     * A season row paints the series' backdrop, not its own poster (the web does the same): the
     * season snapshot carries no landscape art, so the cached show backdrop stands in. The
     * snapshot itself is left untouched for the rest of the row.
     */
    private suspend fun List<ListItem>.withSeasonBackdrops(): List<ListItem> = map { item ->
        if (item.itemType != ListItemType.SEASON) return@map item
        val ref = parseListItemKey(item.itemKey) as? ListItemRef.Season ?: return@map item
        val backdrop = seasonBackdrop(ref.showId) ?: return@map item
        item.copy(meta = (item.meta ?: ListMeta()).copy(stillPath = backdrop))
    }

    private suspend fun seasonBackdrop(showId: Long): String? {
        if (seasonBackdrops.containsKey(showId)) return seasonBackdrops[showId]
        val backdrop = try {
            details.observeDetails("tv", showId).first()?.backdropPath
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
        seasonBackdrops[showId] = backdrop
        return backdrop
    }

    private fun fail(error: Throwable) {
        if (error is CancellationException) throw error
        _uiState.update { it.copy(loadError = true, loading = false) }
    }

    /** Continues filling the rows the banner reports (its action). */
    fun onEnrichMore() {
        viewModelScope.launch {
            if (enrichment.enrichUndrawn(_uiState.value.listId, ENRICH_BATCH) > 0) return@launch
            enrichment.enrichList(_uiState.value.listId, ENRICH_BATCH)
        }
    }

    /** The saved order of the list; only the user's own order allows a manual move. */
    fun onSortModeChange(mode: ListSortMode) {
        val list = _uiState.value.list
        if (list != null && list.sortMode == mode) return
        // Under another order a tap of the reorder mode would write a position the order hides
        // again, so the mode leaves with the order it was built for — even before the row arrives.
        _uiState.update { it.copy(reorderMode = false) }
        if (list == null) return
        viewModelScope.launch {
            writeOrFail { repository.updateListView(list.id, mode, list.typeFilter) }
        }
    }

    /** The saved kind filter of the list. */
    fun onTypeFilterChange(filter: ListTypeFilter) {
        val list = _uiState.value.list ?: return
        if (list.typeFilter == filter) return
        viewModelScope.launch {
            writeOrFail { repository.updateListView(list.id, list.sortMode, filter) }
        }
    }

    /**
     * Pushes a work out of the smart list the user is looking at.
     *
     * The rules are untouched: the work simply stops matching this list until it is restored, and
     * the query, the count and the cover all agree because the exclusion lives in the SQL.
     */
    fun onHideItem(item: ListItem) {
        if (!isSmart) return
        // A smart list holds works only; a season or a person can never be one of its rows.
        val target = when (val ref = parseListItemKey(item.itemKey)) {
            is ListItemRef.Movie -> "movie" to ref.mediaId
            is ListItemRef.Series -> "tv" to ref.mediaId
            else -> null
        } ?: return
        viewModelScope.launch {
            writeOrFail { repository.hideSmartListItem(currentListId(), target.first, target.second) }
        }
    }

    /** Brings back every work this list was hiding. */
    fun onUnhideAll() {
        if (!isSmart) return
        viewModelScope.launch { writeOrFail { repository.restoreSmartListItems(currentListId()) } }
    }

    /** The list every write of this screen belongs to. */
    private fun currentListId(): Long = _uiState.value.listId

    fun onRatingOpen(item: ListItem) = _uiState.update { it.copy(ratingTarget = item) }

    fun onRatingDismiss() = _uiState.update { it.copy(ratingTarget = null) }

    /**
     * The web's whole personal object, saved in one go, then acknowledged with «تراجع» that puts
     * the four values it replaced back through the same write. A failure keeps the sheet open and
     * says so, so the user retries instead of reading a «saved» that never reached Room.
     */
    fun onSavePersonal(
        item: ListItem,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
    ) {
        if (isSmart) return
        // Captured before the write: the items flow re-emits the row after it.
        val previous = PreviousPersonal(
            item = item,
            rating = item.personalRating,
            liked = item.isLiked,
            review = item.review,
            watchedDate = item.watchedDate,
        )
        viewModelScope.launch {
            if (!writeOrFail {
                    repository.setItemPersonal(
                        listId = _uiState.value.listId,
                        itemKey = item.itemKey,
                        rating = rating,
                        isLiked = isLiked,
                        review = review,
                        watchedDate = watchedDate,
                        reviewed = item.reviewed,
                    )
                }
            ) {
                return@launch
            }
            lastPersonal = previous
            _writeEvents.emit(
                CustomListWriteEvent.PersonalSaved(
                    previousRating = previous.rating,
                    previousLiked = previous.liked,
                    previousReview = previous.review,
                    previousWatchedDate = previous.watchedDate,
                ),
            )
            _uiState.update { it.copy(ratingTarget = null) }
        }
    }

    /** Puts the sheet's previous rating, like, review and watched date back — the snackbar's undo. */
    fun onUndoPersonal() {
        val previous = lastPersonal ?: return
        lastPersonal = null
        viewModelScope.launch {
            writeOrFail {
                repository.setItemPersonal(
                    listId = _uiState.value.listId,
                    itemKey = previous.item.itemKey,
                    rating = previous.rating,
                    isLiked = previous.liked,
                    review = previous.review,
                    watchedDate = previous.watchedDate,
                    reviewed = previous.item.reviewed,
                )
            }
        }
    }

    private class PreviousPersonal(
        val item: ListItem,
        val rating: Double?,
        val liked: Boolean,
        val review: String?,
        val watchedDate: Long?,
    )

    /**
     * Runs one write, reporting [CustomListFeedback.WriteFailed] instead of taking the screen down.
     * A success snackbar only ever follows a write Room actually accepted.
     */
    private suspend fun writeOrFail(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        _uiState.update { it.copy(feedback = CustomListFeedback.WriteFailed) }
        false
    }

    /** The snackbar has shown the feedback; the state goes back to quiet. */
    fun onFeedbackShown() = _uiState.update { it.copy(feedback = null) }

    fun onMove(from: Int, to: Int) {
        val items = _uiState.value.items
        if (isSmart || from !in items.indices) return
        val target = to.coerceIn(0, items.lastIndex)
        if (from == target) return
        persistReorder(items, items.moved(from, target))
    }

    /**
     * One-tap like from a card or row, acknowledged with «تراجع» that puts the like it replaced
     * back. Reuses the same personal-object write as the rating sheet so the rating, review and
     * watched date survive untouched.
     */
    fun onToggleLike(item: ListItem) {
        if (isSmart) return
        viewModelScope.launch {
            if (!writeOrFail {
                    repository.setItemPersonal(
                        listId = _uiState.value.listId,
                        itemKey = item.itemKey,
                        rating = item.personalRating,
                        isLiked = !item.isLiked,
                        review = item.review,
                        watchedDate = item.watchedDate,
                        reviewed = item.reviewed,
                    )
                }
            ) {
                return@launch
            }
            lastLike = PreviousLike(item, item.isLiked)
            _writeEvents.emit(CustomListWriteEvent.LikeSaved(previousLiked = item.isLiked))
        }
    }

    /** Puts the like back — the snackbar's undo action. */
    fun onUndoLike() {
        val previous = lastLike ?: return
        lastLike = null
        viewModelScope.launch {
            writeOrFail {
                repository.setItemPersonal(
                    listId = _uiState.value.listId,
                    itemKey = previous.item.itemKey,
                    rating = previous.item.personalRating,
                    isLiked = previous.liked,
                    review = previous.item.review,
                    watchedDate = previous.item.watchedDate,
                    reviewed = previous.item.reviewed,
                )
            }
        }
    }

    private class PreviousLike(val item: ListItem, val liked: Boolean)

    /**
     * Removes one item — immediately, without a confirmation dialog — and offers the undo.
     *
     * The confirmation is kept for the one action that cannot be undone in one tap: deleting the
     * whole list.
     */
    fun onRemove(item: ListItem) {
        if (isSmart) return
        viewModelScope.launch {
            var removed = emptyList<ListItem>()
            if (!writeOrFail {
                    removed = repository.removeItems(_uiState.value.listId, listOf(item.itemKey))
                }
            ) {
                return@launch
            }
            if (removed.isEmpty()) return@launch
            _uiState.update { state ->
                state.copy(items = state.items.filterNot { row -> row.key == item.itemKey })
            }
            stageUndo(removed)
        }
    }

    /**
     * Removes every picked item at once and offers the undo.
     *
     * The deletion is immediate: the rows are gone the moment the user confirms, and the snackbar
     * is what brings them back.
     */
    fun onDeleteSelected() {
        if (isSmart) return
        val keys = _uiState.value.selectedKeys.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            var removed = emptyList<ListItem>()
            if (!writeOrFail {
                    removed = repository.removeItems(_uiState.value.listId, keys)
                }
            ) {
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    items = state.items.filterNot { row -> row.key in keys },
                    selectedKeys = emptySet(),
                    selectionMode = false,
                )
            }
            // A row that was already gone is not a removal: an undo for nothing would claim an
            // item came back when none left.
            if (removed.isEmpty()) return@launch
            stageUndo(removed)
        }
    }

    /**
     * Puts the removed items back where they were, without losing a later move. A failed restore
     * puts the removal back up instead of eating the only copy of the rows, so «تراجع» stays on
     * screen for a retry.
     */
    fun onUndoRemoval() {
        val items = removedItems
        removedItems = emptyList()
        _uiState.update { it.copy(pendingUndo = null) }
        if (items.isEmpty()) return
        val listId = _uiState.value.listId
        val order = mergeIntoCurrentOrder(_uiState.value.items, items)
        viewModelScope.launch {
            if (!writeOrFail { repository.restoreItems(listId, items, order) }) {
                stageUndo(items)
            }
        }
    }

    /** The undo window closed: the removal stands. */
    fun onUndoDismissed() {
        removedItems = emptyList()
        _uiState.update { it.copy(pendingUndo = null) }
    }

    private fun stageUndo(removed: List<ListItem>) {
        removedItems = removed
        undoCounter += 1
        _uiState.update { it.copy(pendingUndo = PendingUndo(undoCounter, removed.size)) }
    }

    /**
     * The key order to restore into: the list's **current** order with each removed row inserted
     * near the place it held before the removal.
     *
     * Writing back the order captured before the removal would be simpler, but it would also throw
     * away any move the user made between the deletion and the undo. The rows kept their positions
     * in [removed], so inserting them into what is on screen now puts them back where they belong
     * and leaves everything else where the user left it.
     */
    private fun mergeIntoCurrentOrder(
        current: List<ListItem>,
        removed: List<ListItem>,
    ): List<String> {
        val merged = current.map { it.key }.toMutableList()
        removed.sortedBy { it.position }.forEach { item ->
            if (item.key !in merged) merged.add(item.position.coerceIn(0, merged.size), item.key)
        }
        return merged
    }

    /** Enters the multi-select mode without picking anything yet. */
    fun onStartSelection() {
        if (isSmart) return
        // The two modes both own the tap, so entering one leaves the other.
        _uiState.update { it.copy(selectionMode = true, reorderMode = false) }
    }

    /** Picks or unpicks one item; the first pick also enters the selection mode. */
    fun onToggleSelection(item: ListItem) {
        _uiState.update { state ->
            val selected = state.selectedKeys
            val next = if (item.key in selected) selected - item.key else selected + item.key
            state.copy(selectedKeys = next, selectionMode = state.selectionMode || next.isNotEmpty())
        }
    }

    /** Picks every item the screen currently shows — the search hits, not the whole list. */
    fun onSelectAll(keys: Set<String>) {
        _uiState.update { state ->
            state.copy(selectedKeys = keys, selectionMode = true)
        }
    }

    /** Leaves the selection mode and drops the picks. */
    fun onClearSelection() {
        _uiState.update { it.copy(selectedKeys = emptySet(), selectionMode = false) }
    }

    /** Enters or leaves the explicit reorder mode of the rows. */
    fun onToggleReorderMode() {
        if (isSmart) return
        _uiState.update { it.copy(reorderMode = !it.reorderMode) }
    }

    /** Moves one item onto the position of another and saves the new order. */
    private fun moveItem(sourceKey: String, targetKey: String) {
        val items = _uiState.value.items
        val from = items.indexOfFirst { it.key == sourceKey }
        val to = items.indexOfFirst { it.key == targetKey }
        if (from < 0 || to < 0 || from == to) return
        persistReorder(items, items.moved(from, to))
    }

    /**
     * Applies the new order on screen, then persists it. A write Room refuses leaves the screen in
     * the order the database still holds: the optimistic rows go back and the failure says itself,
     * so the list on screen never disagrees with the list in Room.
     */
    private fun persistReorder(previous: List<ListItem>, reordered: List<ListItem>) {
        _uiState.update { it.copy(items = reordered) }
        viewModelScope.launch {
            val saved = writeOrFail {
                repository.reorderList(_uiState.value.listId, reordered.map { item -> item.key })
            }
            if (!saved) _uiState.update { it.copy(items = previous) }
        }
    }

    /** Per-item personal rating (MODIFICATIONS §2.3), acknowledged only after Room took it. */
    fun onSetItemRating(item: ListItem, rating: Double?) {
        viewModelScope.launch {
            if (!writeOrFail {
                    repository.setItemRating(_uiState.value.listId, item.itemKey, rating)
                }
            ) {
                return@launch
            }
            _writeEvents.emit(CustomListWriteEvent.RatingSaved)
        }
    }

    /**
     * Saves the item's own images: a custom poster and the stacked secondary poster.
     *
     * The local file paths are what the app renders; the web's raw values are left untouched when
     * the picture came from the device, because a local path is not something the web could read.
     */
    fun onSetItemImages(
        item: ListItem,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) {
        viewModelScope.launch {
            repository.setItemImages(
                listId = _uiState.value.listId,
                itemKey = item.itemKey,
                primaryPath = primaryPath,
                primarySource = primarySource,
                secondaryPath = secondaryPath,
                secondarySource = secondarySource,
            )
        }
    }

    /**
     * Makes the item's poster the cover of the list, or gives the cover back to the list's own
     * order when it already is.
     *
     * The web stores the same two values (`coverMode` and `coverItemKey`), so this is a field the
     * model always had and the screen never offered (docs/LISTS_REFERENCE_PROJECTS.md §3.2).
     */
    fun onToggleItemCover(item: ListItem) {
        val list = _uiState.value.list ?: return
        val isCover = list.coverMode == ListCoverMode.ITEM && list.coverItemKey == item.itemKey
        viewModelScope.launch {
            repository.updatePresentation(
                id = list.id,
                viewMode = list.viewMode,
                contentType = list.contentType,
                coverMode = if (isCover) ListCoverMode.AUTO else ListCoverMode.ITEM,
                coverItemKey = if (isCover) null else item.itemKey,
            )
        }
    }

    /**
     * The cards/rows choice is the web's `viewType`, so it is saved on the list itself — the same
     * field a restored backup carries — instead of living only in this screen's memory.
     */
    fun onViewModeToggle() {
        val list = _uiState.value.list ?: return
        val next = when (list.viewMode) {
            ListViewMode.LIST -> ListViewMode.CARDS
            ListViewMode.CARDS -> ListViewMode.LIST
        }
        viewModelScope.launch {
            repository.updatePresentation(
                id = list.id,
                viewMode = next,
                contentType = list.contentType,
                coverMode = list.coverMode,
                coverItemKey = list.coverItemKey,
            )
        }
    }

    fun onExport() {
        viewModelScope.launch {
            val listId = _uiState.value.listId
            val export = repository.exportList(listId)
            val web = runCatching { webExport.exportList(listId) }.getOrNull()
            val link = runCatching { webExport.shareLinkPayload(listId) }.getOrNull()
            _uiState.update { it.copy(export = export, webPayload = web, shareLinkPayload = link) }
        }
    }

    fun onExportDismiss() = _uiState.update {
        it.copy(export = null, webPayload = null, shareLinkPayload = null)
    }

    private companion object {
        /** Kept modest so the first screen paint is never delayed by network work. */
        const val ENRICH_BATCH = 40
    }
}
