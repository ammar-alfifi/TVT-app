package com.alfifi.tvtracker.feature.library
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.extension.moved
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_NAME_SEPARATOR
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.domain.model.toSnapshot
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A personal write on a custom list, reported to the screen so it can offer «تراجع». */
sealed interface CustomListWriteEvent {

    /**
     * A row's sheet was saved; the undo restores the values it replaced, nulls included.
     *
     * The prior values travel with the event itself, like [LikeSaved]: rapid saves queue their
     * snackbars, and a field-held «previous» would restore the *last* save's values when the
     * user undoes the *first* one on screen.
     */
    data class PersonalSaved(
        val itemKey: String,
        val rating: Double?,
        val liked: Boolean,
        val review: String?,
        val watchedDate: Long?,
        val reviewed: Boolean,
    ) : CustomListWriteEvent

    /** A row's like was flipped; the undo restores [previousLiked] on [itemKey]. */
    data class LikeSaved(val itemKey: String, val previousLiked: Boolean) : CustomListWriteEvent

    /** An item's own rating was saved; it is a single column, so there is nothing to undo. */
    data object RatingSaved : CustomListWriteEvent

    /** Works pushed out of a smart list; the undo brings every one of them back. */
    data class Hidden(val targets: List<SmartListTarget>) : CustomListWriteEvent
}

/**
 * Custom-list state holder. Reordering is applied optimistically to the in-memory list and then
 * persisted, so the UI never waits on the database round-trip.
 *
 * The screen also owns the two modes that make a list a working surface rather than a gallery:
 * the multi-select mode (with its undo) and the explicit reorder mode of the rows.
 */
@HiltViewModel
// One coherent screen: list view, selection, undo, reorder, export — and the title its header must
// read from the snapshot rather than guess from the rows on screen (F5).
@Suppress("TooManyFunctions", "LargeClass")
class CustomListDetailViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val smartLists: SmartListRepository,
    private val enrichment: ListEnrichmentRepository,
    private val details: DetailsRepository,
    @ApplicationContext private val context: Context,
    private val cloudBackup: CloudBackupRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomListDetailUiState())
    val uiState: StateFlow<CustomListDetailUiState> = _uiState.asStateFlow()

    private val _writeEvents = MutableSharedFlow<CustomListWriteEvent>(extraBufferCapacity = 1)
    val writeEvents: SharedFlow<CustomListWriteEvent> = _writeEvents.asSharedFlow()

    private var loadJob: Job? = null

    /** The smart list's enrichment loop: one per open list, replaced when the list changes. */
    private var enrichJob: Job? = null
    private var enrichWorkJob: Job? = null
    private var enrichWindow: Int = -1

    /** The rows a removal took out, kept until the user undoes it or the window closes. */
    private var removedItems: List<ListItem> = emptyList()

    /** Counts the removals, so every one of them gets its own snackbar. */
    private var undoCounter = 0L

    /** The catalog policy of this screen: one automatic page per fetch shape (D-F). */
    private val catalog = SmartListCatalogFetcher(
        smartLists = smartLists,
        scope = viewModelScope,
        readState = { _uiState.value.catalogState },
        writeState = { state -> _uiState.update { it.copy(catalogState = state) } },
        onFetched = { result ->
            // A stored page wrote browse rows; keep the header provisional until the refreshed
            // rows/stats emission lands instead of flashing the pre-fetch total.
            if (result is SmartListCatalogResult.Stored && result.added > 0) {
                _uiState.update { it.copy(catalogCountPending = true) }
            }
        },
    )

    /** The series backdrop behind every season row, resolved once per show from the details cache. */
    private val seasonBackdrops = mutableMapOf<Long, String?>()

    /** Idempotent: re-entering the same list keeps the existing collectors. */
    fun load(listId: Long) {
        if (loadJob?.isActive == true && _uiState.value.listId == listId) return
        loadJob?.cancel()
        // Nothing of the previous list may survive: its undo payload would otherwise be restored
        // into this one, and its selection and reorder picks would point at rows that are not here.
        removedItems = emptyList()
        catalog.reset()
        seasonBackdrops.clear()
        enrichJob?.cancel()
        enrichWorkJob?.cancel()
        enrichJob = null
        enrichWorkJob = null
        enrichWindow = -1
        _uiState.value = CustomListDetailUiState(listId = listId, loading = true)
        loadJob = viewModelScope.launch {
            // The header follows every list-field write, so a new sort mode, type filter or name
            // reaches the screen at once. The row collector below is keyed only by fields that can
            // change the rows: renaming a smart list updates the title without restarting its query.
            launch {
                repository.observeLists()
                    .map { lists -> lists.firstOrNull { it.id == listId } to lists.namesById() }
                    .distinctUntilChanged()
                    .catch { fail(it) }
                    .collect { (list, names) ->
                        _uiState.update { it.copy(list = list, listNames = names, loading = false) }
                    }
            }
            launch {
                combine(
                    repository.observeLists()
                        .map { lists -> lists.firstOrNull { list -> list.id == listId } },
                    // The page window is part of the query: «تحميل المزيد» widens it in place.
                    _uiState.map { state -> state.pageLimit to state.query }.distinctUntilChanged(),
                ) { list, window -> list to window }
                    .map { (list, window) -> RowQuery.of(list, window.first, window.second) }
                    // Renaming a smart list must not restart its query; its rules or order must.
                    .distinctUntilChanged()
                    .catch { fail(it) }
                    .collectLatest { query -> collectItems(query) }
            }
            launch {
                showTitleOf(smartLists, repository, listId)?.let { title ->
                    _uiState.update { it.copy(showTitle = title) }
                }
            }
            launch {
                smartLists.observeHiddenTargets(listId)
                    .catch { fail(it) }
                    .collect { targets -> _uiState.update { it.copy(hidden = targets) } }
            }
            launch {
                enrichment.observePendingCount(listId)
                    .catch { fail(it) }
                    .collect { pending ->
                        // A smart list counts its own waiting rows; this stream would always say 0.
                        if (_uiState.value.smartDefinition == null) {
                            _uiState.update { it.copy(pendingEnrichment = pending) }
                        }
                    }
            }
            // Imported lists arrive as keys. Two passes, because only one of them is «loading»:
            // first the rows with nothing to draw — the banner's own count — until none is left,
            // then one silent pass that fills the cards' metadata for rows already on screen.
            launch {
                // A smart list stores no rows, so there is nothing to enrich for it.
                while (_uiState.value.smartDefinition == null && enrichment.enrichUndrawn(listId) > 0) {
                    // The rows themselves arrive through the flow as each batch is written.
                }
                if (_uiState.value.smartDefinition == null) enrichment.enrichList(listId)
            }
        }
    }

    /**
     * Streams the list's rows: a smart list's are computed from its rules, a plain list's are the
     * stored `custom_list_items`. Season backdrops only apply to stored rows (a smart list holds
     * movies and series), so the smart branch maps straight to the screen.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun collectItems(query: RowQuery) {
        val definition = query.definition
        if (definition != null) {
            val sort = query.sort.toSmartSort() ?: SmartListSort.RELEVANCE
            smartLists.observePage(
                listId = _uiState.value.listId,
                offset = 0,
                limit = query.pageLimit,
                query = query.query,
            )
                .catch { fail(it) }
                .collect { page ->
                    _uiState.update {
                        // A list that fits the whole-list limit is read whole, like a manual list.
                        // The window is part of the query, so this widens it exactly once.
                        val whole = page.totalCount <= SMART_LIST_ALL_LIMIT
                        val window = if (whole) maxOf(it.pageLimit, page.totalCount) else it.pageLimit
                        it.copy(
                            items = page.items,
                            itemsLoaded = true,
                            // The count comes from the same query, so the header can never claim
                            // a number the rows do not add up to.
                            totalCount = page.totalCount,
                            pageLimit = window,
                            canLoadMore = page.items.size < page.totalCount,
                            catalogCountPending = false,
                        )
                    }
                    // Decided after the first read, because the page's own size is the answer:
                    // a full window needs no fetch (D-F).
                    catalog.onPage(definition, sort, page.totalCount)
                    enrichDrawnRows(page.items.size)
                }
            return
        }
        repository.observeListItems(_uiState.value.listId)
            .map { items -> items.withSeasonBackdrops() }
            .catch { fail(it) }
            .collect { items ->
                _uiState.update {
                    it.copy(
                        items = items,
                        itemsLoaded = true,
                        totalCount = items.size,
                        canLoadMore = false,
                    )
                }
            }
    }

    /**
     * Everything one read of the rows depends on. The list's name, cover and description are not
     * here: changing them updates the header without restarting the query.
     */
    private data class RowQuery(
        val definition: SmartListDefinition?,
        val sort: ListSortMode,
        val typeFilter: ListTypeFilter,
        val pageLimit: Int,
        /** The screen's search: part of the smart list's SQL, never of a manual list's read. */
        val query: String,
    ) {
        companion object {
            fun of(list: CustomList?, pageLimit: Int, query: String) = RowQuery(
                definition = (list?.kind as? CustomListKind.Smart)?.definition,
                sort = list?.sortMode ?: ListSortMode.MANUAL,
                typeFilter = list?.typeFilter ?: ListTypeFilter.ALL,
                pageLimit = pageLimit,
                query = query,
            )
        }
    }

    /**
     * Fills the shared snapshot of the rows on screen, in the background, in batches.
     *
     * Only the drawn window is asked for (D-H), and only once per frame: a running pass is not
     * restarted by an unrelated re-emission. The banner's count comes from SQL, so it reports the
     * rows that are actually still waiting — never a guess made here.
     */
    private fun enrichDrawnRows(window: Int) {
        val listId = _uiState.value.listId
        // A widened window («تحميل المزيد») must restart the pass: the collectors are bound
        // to the window they started with, and an old-window job would freeze enrichment
        // (and its banner count) at the rows drawn when it began.
        if (enrichJob?.isActive == true && enrichWindow == window) return
        enrichJob?.cancel()
        enrichWorkJob?.cancel()
        enrichWindow = window
        enrichJob = viewModelScope.launch {
            enrichment.observeSmartPendingCount(listId, window)
                .catch { fail(it) }
                .collect { pending -> _uiState.update { it.copy(pendingEnrichment = pending) } }
        }
        enrichWorkJob = viewModelScope.launch {
            // Batches of RESOLVE batches; the rows arrive through the page flow as each lands.
            while (enrichment.enrichSmartList(listId, window, ENRICH_BATCH) > 0) {
                if (_uiState.value.listId != listId) return@launch
            }
        }
    }

    /** The screen's search: a smart list asks SQL for every match, a manual list filters locally. */
    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    /**
     * One more page of a smart list.
     *
     * The window widens instead of moving an offset: the order is total and tie-broken by identity,
     * so rows already shown cannot shift, repeat or fall into a gap.
     */
    fun onLoadMore() {
        val definition = _uiState.value.smartDefinition ?: return
        _uiState.update { it.copy(pageLimit = it.pageLimit + SMART_PAGE_SIZE) }
        // The same gesture widens the local window and asks the catalog for its next page — but
        // only while TMDB still has one, and never a second time on a failed list.
        catalog.loadMore(definition, _uiState.value.sortMode.toSmartSort() ?: SmartListSort.RELEVANCE)
    }

    /**
     * «جلب المزيد من الكتالوج» / retry after a failed fetch.
     *
     * A short or empty list has no wider local window to ask for; the catalog page is still
     * available, so this requests it without touching `pageLimit`.
     */
    fun onLoadMoreFromCatalog() {
        val definition = _uiState.value.smartDefinition ?: return
        catalog.loadMore(definition, _uiState.value.sortMode.toSmartSort() ?: SmartListSort.RELEVANCE)
    }

    /**
     * True for a list whose rows come from a query. The rows are read-only only in what the rules
     * own — membership, order and removal — every personal edit is allowed and stored on the row
     * this list keeps for the work.
     */
    private val hasSmartDefinition: Boolean
        get() = _uiState.value.smartDefinition != null

    /**
     * Writes the smart list's own row for [item], so a personal edit has somewhere to land.
     *
     * Every personal writer is an `UPDATE` keyed by `(listId, itemKey)`: without a row it changes
     * nothing, silently, and the card snapped back to the old value on the next emission. The row
     * is membership-neutral — the query still decides what the list holds — and an existing row
     * keeps its position.
     */
    private suspend fun materialize(item: ListItem): Boolean {
        val ref = parseListItemKey(item.itemKey) ?: return false
        return writeOrFail { repository.addToList(currentListId(), ref, item.toSnapshot()) }
    }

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
        seasonBackdrops[showId]?.let { return it }
        val backdrop = try {
            details.observeDetails("tv", showId).first()?.backdropPath
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
        // Only a found backdrop is cached: caching "none yet" would hide it forever.
        if (backdrop != null) seasonBackdrops[showId] = backdrop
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
        if (!hasSmartDefinition) return
        val request = hideRequest(item) ?: return
        hide(listOf(request))
    }

    /** The exception identity plus the display snapshot captured at tap time. */
    private data class HideRequest(
        val target: SmartListTarget,
        val title: String?,
        val imagePath: String?,
    )

    private fun hideRequest(item: ListItem): HideRequest? {
        val target = hideTarget(item.itemKey) ?: return null
        val ref = parseListItemKey(item.itemKey)
        val primary = item.title.takeIf { it.isNotBlank() } ?: when (ref) {
            is ListItemRef.Episode -> context.getString(R.string.library_episode_fallback, ref.episodeNumber)
            is ListItemRef.Season -> context.getString(R.string.library_season_fallback, ref.seasonNumber)
            else -> null
        }
        val title = when (ref) {
            is ListItemRef.Episode,
            is ListItemRef.Season,
            -> listOfNotNull(item.workTitle?.takeIf { it.isNotBlank() }, primary)
                .distinct()
                .joinToString(SMART_LIST_NAME_SEPARATOR)
                .takeIf { it.isNotBlank() }

            else -> primary ?: item.workTitle?.takeIf { it.isNotBlank() }
        }
        return HideRequest(
            target = target,
            title = title,
            imagePath = item.effectiveImagePath?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * The exception's identity is the full legal one: hiding an episode never hides its show, and
     * every key this screen can select maps to exactly one target.
     */
    private fun hideTarget(itemKey: String): SmartListTarget? = when (val ref = parseListItemKey(itemKey)) {
        is ListItemRef.Movie -> SmartListTarget.Work("movie", ref.mediaId)
        is ListItemRef.Series -> SmartListTarget.Work("tv", ref.mediaId)
        is ListItemRef.Episode -> SmartListTarget.Episode(
            showMediaType = "tv",
            showId = ref.showId,
            season = ref.seasonNumber,
            episode = ref.episodeNumber,
        )
        is ListItemRef.Season,
        is ListItemRef.Person,
        is ListItemRef.Character,
        -> SmartListTarget.Other(itemKey)
        null -> null
    }

    /** «إخفاء المحدد»: the selection mode's action on a list whose rows the rules own. */
    private fun hideSelected(keys: List<String>) {
        val items = _uiState.value.items
        val requests = keys.mapNotNull { key ->
            items.firstOrNull { it.itemKey == key }?.let(::hideRequest)
        }
        if (requests.isEmpty()) return
        hide(requests, clearSelection = true)
    }

    /** Pushes [requests] out and offers «تراجع»: the removal of a row is one tap and one way back. */
    private fun hide(requests: List<HideRequest>, clearSelection: Boolean = false) {
        viewModelScope.launch {
            val listId = currentListId()
            val hidden = mutableListOf<SmartListTarget>()
            var failed = false
            for (request in requests) {
                try {
                    smartLists.hide(listId, request.target, request.title, request.imagePath)
                    hidden += request.target
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    failed = true
                }
            }
            if (failed) {
                _uiState.update { it.copy(feedback = CustomListFeedback.WriteFailed) }
            }
            if (hidden.isEmpty()) return@launch
            if (clearSelection) {
                _uiState.update { it.copy(selectedKeys = emptySet(), selectionMode = false) }
            }
            hiddenTargets = hidden
            _writeEvents.emit(CustomListWriteEvent.Hidden(hidden))
        }
    }

    /** The snackbar's undo: the works that snackbar's hide pushed out come back. */
    fun onUndoHide(targets: List<SmartListTarget> = hiddenTargets) {
        hiddenTargets = emptyList()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val listId = currentListId()
            writeOrFail { targets.forEach { target -> smartLists.unhide(listId, target) } }
        }
    }

    /** Brings one hidden work back, from the «المخفي» list. */
    fun onRestoreTarget(target: SmartListTarget) {
        viewModelScope.launch { writeOrFail { smartLists.unhide(currentListId(), target) } }
    }

    /** The targets the last hide pushed out, kept until the snackbar's undo or its dismissal. */
    private var hiddenTargets: List<SmartListTarget> = emptyList()

    /** Brings back every exception of this list, leaving its definition untouched. */
    fun onRestoreEveryTarget() {
        if (!hasSmartDefinition) return
        viewModelScope.launch { writeOrFail { smartLists.restore(currentListId()) } }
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
        // Captured before the write: the items flow re-emits the row after it. The payload
        // travels with the event, so this snackbar's undo restores this save's prior values
        // even if a later save lands while it is still on screen.
        val previous = CustomListWriteEvent.PersonalSaved(
            itemKey = item.itemKey,
            rating = item.personalRating,
            liked = item.isLiked,
            review = item.review,
            watchedDate = item.watchedDate,
            reviewed = item.reviewed,
        )
        viewModelScope.launch {
            if (hasSmartDefinition && !materialize(item)) return@launch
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
            _writeEvents.emit(previous)
            _uiState.update { it.copy(ratingTarget = null) }
        }
    }

    /**
     * Puts the sheet's previous rating, like, review and watched date back — the snackbar's undo.
     *
     * The values come from the event itself, not a side field: rapid saves queue their
     * snackbars, and a field-held «previous» would restore the *last* save's values when the
     * user undoes the *first* one on screen.
     */
    fun onUndoPersonal(previous: CustomListWriteEvent.PersonalSaved) {
        viewModelScope.launch {
            writeOrFail {
                repository.setItemPersonal(
                    listId = _uiState.value.listId,
                    itemKey = previous.itemKey,
                    rating = previous.rating,
                    isLiked = previous.liked,
                    review = previous.review,
                    watchedDate = previous.watchedDate,
                    reviewed = previous.reviewed,
                )
            }
        }
    }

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
        if (hasSmartDefinition || from !in items.indices) return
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
        viewModelScope.launch {
            if (hasSmartDefinition && !materialize(item)) return@launch
            // Read the row fresh: the passed-in copy can be older than a rating/review save.
            val current = _uiState.value.items.firstOrNull { it.itemKey == item.itemKey } ?: item
            if (!writeOrFail {
                    repository.setItemPersonal(
                        listId = _uiState.value.listId,
                        itemKey = current.itemKey,
                        rating = current.personalRating,
                        isLiked = !current.isLiked,
                        review = current.review,
                        watchedDate = current.watchedDate,
                        reviewed = current.reviewed,
                    )
                }
            ) {
                return@launch
            }
            _writeEvents.emit(
                CustomListWriteEvent.LikeSaved(itemKey = current.itemKey, previousLiked = current.isLiked),
            )
        }
    }

    /**
     * Puts the like back — the snackbar's undo action.
     *
     * The target comes from the event itself, not a side field: rapid flips queue their
     * snackbars, and a field-held «previous» would restore the *last* flip's value when the
     * user undoes the *first* one on screen.
     */
    fun onUndoLike(itemKey: String, previousLiked: Boolean) {
        val current = _uiState.value.items.firstOrNull { it.itemKey == itemKey } ?: return
        viewModelScope.launch {
            // Only the like is restored: rating/review/date come from the row as it is now,
            // so undoing a like can never revert an intervening personal edit.
            writeOrFail {
                repository.setItemPersonal(
                    listId = _uiState.value.listId,
                    itemKey = current.itemKey,
                    rating = current.personalRating,
                    isLiked = previousLiked,
                    review = current.review,
                    watchedDate = current.watchedDate,
                    reviewed = current.reviewed,
                )
            }
        }
    }

    /**
     * Removes one item — immediately, without a confirmation dialog — and offers the undo.
     *
     * The confirmation is kept for the one action that cannot be undone in one tap: deleting the
     * whole list.
     */
    fun onRemove(item: ListItem) {
        if (hasSmartDefinition) return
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
        val keys = _uiState.value.selectedKeys.toList()
        if (keys.isEmpty()) return
        // A rule-owned row cannot be deleted; the same gesture pushes the picked works out.
        if (hasSmartDefinition) return hideSelected(keys)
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
        // Successive removals inside one undo window merge into that window's undo:
        // replacing the slot would make the first removal unrecoverable.
        removedItems = removedItems + removed
        undoCounter += 1
        _uiState.update { it.copy(pendingUndo = PendingUndo(undoCounter, removedItems.size)) }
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
        if (hasSmartDefinition) return
        _uiState.update { it.copy(reorderMode = !it.reorderMode) }
    }

    /**
     * Applies the new order on screen, then persists it. A write Room refuses leaves the screen in
     * the order the database still holds: the optimistic rows go back and the failure says itself,
     * so the list on screen never disagrees with the list in Room.
     */
    private fun persistReorder(previous: List<ListItem>, reordered: List<ListItem>) {
        val optimistic = reordered.mapIndexed { index, item -> item.copy(position = index) }
        _uiState.update { it.copy(items = optimistic) }
        viewModelScope.launch {
            val saved = writeOrFail {
                repository.reorderList(_uiState.value.listId, reordered.map { item -> item.key })
            }
            if (!saved) {
                _uiState.update { state ->
                    if (state.items.map { it.key } == reordered.map { it.key }) {
                        state.copy(items = previous)
                    } else {
                        state
                    }
                }
            }
        }
    }

    /** Per-item personal rating (MODIFICATIONS §2.3), acknowledged only after Room took it. */
    fun onSetItemRating(item: ListItem, rating: Double?) {
        viewModelScope.launch {
            if (hasSmartDefinition && !materialize(item)) return@launch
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
            if (hasSmartDefinition && !materialize(item)) return@launch
            val replaced = listOfNotNull(item.customImagePath, item.secondaryImagePath)
                .filter { path -> path != primaryPath && path != secondaryPath }
            val saved = writeOrFail {
                repository.setItemImages(
                    listId = _uiState.value.listId,
                    itemKey = item.itemKey,
                    primaryPath = primaryPath,
                    primarySource = primarySource,
                    secondaryPath = secondaryPath,
                    secondarySource = secondarySource,
                )
            }
            // Only now that the row points at the new images may the old files go.
            if (saved) {
                replaced.forEach { path ->
                    com.alfifi.tvtracker.feature.library.ui.deleteStoredImage(context, path)
                }
            }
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
            // The cover is a field of the list, but the item it points at needs its row to survive
            // a later rule change: the hub draws the cover from that row.
            if (hasSmartDefinition && !materialize(item)) return@launch
            writeOrFail {
                repository.updatePresentation(
                    id = list.id,
                    viewMode = list.viewMode,
                    contentType = list.contentType,
                    coverMode = if (isCover) ListCoverMode.AUTO else ListCoverMode.ITEM,
                    coverItemKey = if (isCover) null else item.itemKey,
                )
            }
        }
    }

    /** Opens the share dialog and mints this list's live link behind it. */
    fun onShare() {
        val list = _uiState.value.list ?: return
        _uiState.update {
            it.copy(
                shareListName = list.name,
                shareListId = list.shareId,
                shareLiveLink = null,
                sharePending = true,
                shareRevoking = false,
                shareRevoked = false,
                shareFailed = false,
            )
        }
        viewModelScope.launch {
            val link = runCatchingCancellable {
                (cloudBackup.publishListShare(list.name, list.shareId) as? CloudResult.Success)?.value
            }.getOrNull()
            _uiState.update {
                if (it.shareListId != list.shareId) {
                    it
                } else {
                    it.copy(shareLiveLink = link, sharePending = false, shareFailed = link == null)
                }
            }
        }
    }

    fun onShareDismiss() = _uiState.update {
        it.copy(
            shareListName = null,
            shareListId = null,
            shareLiveLink = null,
            sharePending = false,
            shareRevoking = false,
            shareRevoked = false,
            shareFailed = false,
        )
    }

    /** Stops the live link handed out for this list; the result is reported, never assumed. */
    fun onRevokeLiveLink() {
        val state = _uiState.value
        val listName = state.shareListName ?: return
        if (state.shareRevoking) return
        _uiState.update { it.copy(shareRevoking = true, shareFailed = false) }
        viewModelScope.launch {
            val revoked = runCatchingCancellable {
                cloudBackup.revokeListShare(listName, state.shareListId) is CloudResult.Success
            }.getOrDefault(false)
            _uiState.update { current ->
                if (current.shareListName != listName) {
                    current
                } else if (revoked) {
                    current.copy(
                        shareLiveLink = null,
                        shareRevoking = false,
                        shareRevoked = true,
                        shareFailed = false,
                    )
                } else {
                    current.copy(shareRevoking = false, shareFailed = true)
                }
            }
        }
    }

    private companion object {
        /** Kept modest so the first screen paint is never delayed by network work. */
        const val ENRICH_BATCH = 40
    }
}

/** The name of every list, so «من قائمة 12» can read as the name its user gave it. */
private fun List<CustomList>.namesById(): Map<Long, String> = associate { it.id to it.name }

/**
 * The title of the show a «حلقات مسلسل بعينه» rule points at.
 *
 * Resolved from the library/followed shows first, so an empty or all-hidden list still names the
 * show it was built for; the list's snapshot is only the fallback when the library no longer
 * carries it.
 */
private suspend fun showTitleOf(
    smartLists: SmartListRepository,
    library: LibraryRepository,
    listId: Long,
): String? {
    val showId = runCatchingCancellable {
        (smartLists.observeKind(listId).first() as? CustomListKind.Smart)
            ?.definition?.conditions?.showId
    }.getOrNull()
    val fromLibrary = showId?.let { id ->
        runCatchingCancellable {
            library.observeAllEntries().first()
                .firstOrNull { entry -> entry.mediaType == "tv" && entry.mediaId == id }
                ?.title
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: runCatchingCancellable {
                library.observeContinueWatching().first()
                    .firstOrNull { show -> show.mediaId == id }
                    ?.title
            }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    return fromLibrary ?: runCatchingCancellable {
        smartLists.observePage(listId = listId, offset = 0, limit = 1)
            .first().items.firstOrNull()?.workTitle
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
