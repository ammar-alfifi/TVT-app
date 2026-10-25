package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.feature.library.data.ContinueWatchingPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Library state holder. Every section is an independent Room stream, so a rating/watched toggle
 * made on the details screen updates the counters and grids without any refresh call.
 *
 * The kind filter drives *both* the watchlist/watched lists and the header counters, so a counter
 * can never disagree with the list under it («المشاهدة لاحقاً 1» next to an empty grid is
 * impossible); "الكل" (null) shows the whole library everywhere.
 *
 * A failing stream never degrades into an empty grid: it flips [LibraryUiState.loadError] so the
 * screen can offer [refresh] instead of claiming the user has nothing saved.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one accessor per library action keeps the screen wiring trivial.
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val webExport: WebExportRepository,
    private val continueWatchingPreferences: ContinueWatchingPreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    /** Drives the watchlist/watched streams and the counters; null = "الكل". */
    private val kindFlow = MutableStateFlow<MediaKind?>(null)

    private val jobs = mutableListOf<Job>()

    init {
        refresh()
    }

    /** Re-subscribes every stream; used both on first composition and by the error retry. */
    fun refresh() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        _uiState.update { it.copy(loadError = false, loading = true) }
        observe(kindFlow.flatMapLatest { repository.observeStats(it?.raw) }) { stats ->
            copy(stats = stats, loading = false)
        }
        observe(repository.observeLists()) { copy(lists = it) }
        observe(repository.observeFolders()) { copy(folders = it) }
        observe(kindFlow.flatMapLatest { repository.observeWatchlist(it?.raw) }) { copy(watchlist = it) }
        observe(kindFlow.flatMapLatest { repository.observeWatched(it?.raw) }) { copy(watched = it) }
        observe(repository.observeRated()) { copy(rated = it) }
        observe(repository.observeWatchLog()) { copy(watchLog = it) }
        observe(
            combine(
                repository.observeContinueWatching(),
                continueWatchingPreferences.dismissed,
            ) { shows, dismissed -> shows.filterNot { it.isDismissedFromRail(dismissed) } },
        ) { copy(continueWatching = it) }
        observe(continueWatchingPreferences.collapsed) { copy(continueWatchingCollapsed = it) }
    }

    private fun <T> observe(flow: Flow<T>, reduce: LibraryUiState.(T) -> LibraryUiState) {
        jobs += viewModelScope.launch {
            flow.catch { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(loadError = true, loading = false) }
            }.collect { value -> _uiState.update { it.reduce(value) } }
        }
    }

    fun onTabSelect(tab: LibraryTab) = _uiState.update { it.copy(tab = tab) }

    fun onKindSelect(kind: MediaKind?) {
        if (kindFlow.value == kind) return
        kindFlow.value = kind
        _uiState.update { it.copy(kind = kind) }
    }

    fun onRatingFilterSelect(filter: RatingFilter) =
        _uiState.update { it.copy(ratingFilter = filter) }

    fun onRatingSortSelect(sort: RatingSort) = _uiState.update { it.copy(ratingSort = sort) }

    /** Reorders the already-loaded watchlist/watched rows; no query is re-run. */
    fun onMediaSortSelect(sort: MediaSort) = _uiState.update { it.copy(sort = sort) }

    fun onLogFilterSelect(filter: WatchLogFilter) =
        _uiState.update { it.copy(logFilter = filter) }

    /** Moves one viewing in the log to a user-picked date; the watched flag stays set. */
    fun onLogDateChange(entry: WatchLogEntry, watchedAt: Long) {
        viewModelScope.launch { repository.setWatchLogDate(entry, watchedAt) }
    }

    /** Removes one viewing from the log by clearing its watched flag. */
    fun onLogRemove(entry: WatchLogEntry) {
        viewModelScope.launch { repository.removeWatchLogEntry(entry) }
    }

    /** Folds or unfolds the continue-watching rail; the choice survives the next launch. */
    fun onContinueWatchingToggle() {
        val collapsed = !uiState.value.continueWatchingCollapsed
        _uiState.update { it.copy(continueWatchingCollapsed = collapsed) }
        viewModelScope.launch { continueWatchingPreferences.setCollapsed(collapsed) }
    }

    /** Hides one show until another episode of it is watched. */
    fun onContinueWatchingDismiss(show: ContinueWatchingShow) {
        viewModelScope.launch {
            continueWatchingPreferences.dismiss(show.mediaId, show.watchedEpisodes)
        }
    }

    /** Puts a dismissed show back on the rail (the snackbar's «تراجع»). */
    fun onContinueWatchingUndo(mediaId: Long) {
        viewModelScope.launch { continueWatchingPreferences.restore(mediaId) }
    }

    /** Clears every active filter so a filtered-empty grid can show the user's real library. */
    fun onClearFilters() {
        kindFlow.value = null
        _uiState.update {
            it.copy(kind = null, ratingFilter = RatingFilter.ALL)
        }
    }

    fun onDeleteList(id: Long) {
        viewModelScope.launch { repository.deleteList(id) }
    }

    /** Creates a folder inside [parentId] (null = top level) — the web's «إضافة مجلد». */
    fun onCreateFolder(name: String, parentId: Long?) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.createFolder(name.trim(), parentId) }
    }

    fun onRenameFolder(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.renameFolder(id, name.trim()) }
    }

    /** Removes the folder only: its lists and sub-folders move up one level. */
    fun onDeleteFolder(id: Long) {
        viewModelScope.launch { repository.deleteFolder(id) }
    }

    fun onMoveListToFolder(listId: Long, folderId: Long?) {
        viewModelScope.launch { repository.moveListToFolder(listId, folderId) }
    }

    /** Every list, in the web's backup shape, ready to be shared back into the cloud. */
    fun onExportWebBackup() {
        viewModelScope.launch {
            val outcome = runCatching { webExport.exportBackup() }
            _uiState.update {
                it.copy(
                    webBackup = outcome.getOrNull(),
                    webBackupEmpty = outcome.isSuccess && outcome.getOrNull() == null,
                    webBackupFailed = outcome.isFailure,
                )
            }
        }
    }

    fun onWebBackupHandled() = _uiState.update {
        it.copy(webBackup = null, webBackupEmpty = false, webBackupFailed = false)
    }
}
