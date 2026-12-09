package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of the watch log, which lives in the account tab because it is history, while the
 * library holds the current state («قائمة الانتظار» and «تمت المشاهدة»).
 *
 * Both corrective actions write through the library repository: changing a date moves the flag's
 * date, and removing an entry clears the same flag the details screen toggles.
 */
@HiltViewModel
class WatchLogViewModel @Inject constructor(
    private val library: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WatchLogUiState())
    val uiState: StateFlow<WatchLogUiState> = _uiState.asStateFlow()

    /** One-shot acknowledgement of a date move, carrying what an undo must restore. */
    data class DateChangeEvent(
        val entry: WatchLogEntry,
        val previousWatchedAt: Long,
        /** The date this move set; an undo fires only while the entry still carries it. */
        val newWatchedAt: Long = entry.watchedAt,
    )

    private val _events = MutableSharedFlow<DateChangeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DateChangeEvent> = _events.asSharedFlow()

    /** One-shot acknowledgement of a removal, carrying what an undo must restore. */
    data class RemovalEvent(val entry: WatchLogEntry, val previousWatchedAt: Long)

    private val _removalEvents = MutableSharedFlow<RemovalEvent>(extraBufferCapacity = 8)
    val removalEvents: SharedFlow<RemovalEvent> = _removalEvents.asSharedFlow()

    init {
        refresh()
    }

    /** The one live collector; a retry replaces it instead of stacking a second one. */
    private var refreshJob: Job? = null

    /** Re-subscribes the log stream; used on first composition and by the error retry. */
    fun refresh() {
        // Each retry used to add another collector over the same Room flow, so a screen retried
        // twice rebuilt and re-sorted the whole log twice per emission.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, loadError = false) }
            library.observeWatchLog()
                .catch { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { it.copy(loadError = true, loading = false) }
                }
                .collect { entries ->
                    _uiState.update { it.copy(entries = entries, loading = false, loadError = false) }
                }
        }
    }

    fun onFilterSelect(filter: WatchLogFilter) = _uiState.update { it.copy(filter = filter) }

    /** Runs one corrective write; a refusal is announced, never a crash. */
    private fun launchWrite(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update { it.copy(writeFailed = true) }
            }
        }
    }

    /** The failure snackbar has shown; the next refusal needs a fresh one. */
    fun onWriteFailureShown() = _uiState.update { it.copy(writeFailed = false) }

    private fun WatchLogEntry.sameViewing(other: WatchLogEntry): Boolean =
        mediaId == other.mediaId && mediaType == other.mediaType &&
            season == other.season && episode == other.episode

    /** Moves one viewing to a user-picked date; the watched flag stays set. */
    fun onDateChange(entry: WatchLogEntry, watchedAt: Long) {
        launchWrite {
            library.setWatchLogDate(entry, watchedAt)
            _events.emit(DateChangeEvent(entry, entry.watchedAt, newWatchedAt = watchedAt))
        }
    }

    /** Restores the date a viewing had before its last move — only if it still carries that move. */
    fun onUndoDateChange(entry: WatchLogEntry, previousWatchedAt: Long, newWatchedAt: Long? = null) {
        if (newWatchedAt != null) {
            val current = _uiState.value.entries.firstOrNull { it.sameViewing(entry) } ?: return
            if (current.watchedAt != newWatchedAt) return
        }
        launchWrite { library.setWatchLogDate(entry, previousWatchedAt) }
    }

    /** Removes one viewing from the log by clearing its watched flag. */
    fun onRemove(entry: WatchLogEntry) {
        launchWrite {
            library.removeWatchLogEntry(entry)
            // A series removal also clears its watched episodes; the one existing restore call
            // cannot bring those back, so offering an undo here would promise a partial result.
            if (!entry.isSeries) _removalEvents.emit(RemovalEvent(entry, entry.watchedAt))
        }
    }

    /** Puts a removed viewing back with its watched flag and original date, in one existing write. */
    fun onUndoRemove(entry: WatchLogEntry, previousWatchedAt: Long) {
        // Already back on the log (re-watched since): restoring would rewrite its new date.
        if (_uiState.value.entries.any { it.sameViewing(entry) }) return
        launchWrite { library.setWatchLogDate(entry, previousWatchedAt) }
    }
}
