package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.feature.library.data.PinnedListPreferences
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of one pinned list.
 *
 * Every write goes through [DetailsRepository]'s media-level methods — the same ones the details
 * screen calls — so a rating, a like, a review or a removal here is the global personal state and
 * never a copy stored for this screen.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one accessor per row action keeps the screen wiring trivial.
class PinnedListDetailViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val details: DetailsRepository,
    private val preferences: PinnedListPreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PinnedListDetailUiState())
    val uiState: StateFlow<PinnedListDetailUiState> = _uiState.asStateFlow()

    private var boundKind: PinnedListKind? = null
    private var streamJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.viewMode.collect { mode -> _uiState.update { it.copy(viewMode = mode) } }
        }
    }

    /** Binds the screen to one pinned list; repeated calls with the same kind are a no-op. */
    fun bind(kind: PinnedListKind) {
        if (boundKind == kind && streamJob?.isActive == true) return
        boundKind = kind
        _uiState.update {
            it.copy(
                kind = kind,
                loading = true,
                loadError = false,
                ratingTarget = null,
                pendingRemoval = null,
            )
        }
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val source: Flow<List<LibraryEntry>> = when (kind) {
                PinnedListKind.WATCHLIST -> library.observeWatchlist(null)
                PinnedListKind.WATCHED -> library.observeWatched(null)
                PinnedListKind.RATED -> library.observeRated()
            }
            source.catch { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(loadError = true, loading = false) }
            }.collect { entries ->
                _uiState.update { it.copy(entries = entries, loading = false) }
            }
        }
    }

    /** Retry after a failed Room stream. */
    fun onRetry() {
        boundKind = null
        bind(_uiState.value.kind)
    }

    fun onKindFilter(kind: MediaKind?) = _uiState.update { it.copy(kindFilter = kind) }

    fun onSort(sort: PinnedSort) = _uiState.update { it.copy(sort = sort) }

    /** Flips between the rich rows (default) and the poster grid; the choice is remembered. */
    fun onViewModeToggle() {
        val next = when (_uiState.value.viewMode) {
            PinnedListViewMode.ROWS -> PinnedListViewMode.GRID
            PinnedListViewMode.GRID -> PinnedListViewMode.ROWS
        }
        _uiState.update { it.copy(viewMode = next) }
        viewModelScope.launch { preferences.setViewMode(next) }
    }

    fun onRatingOpen(entry: LibraryEntry) = _uiState.update { it.copy(ratingTarget = entry) }

    fun onRatingDismiss() = _uiState.update { it.copy(ratingTarget = null) }

    fun onToggleLike(entry: LibraryEntry) {
        viewModelScope.launch {
            details.setLiked(entry.toSummary(), !entry.isLiked)
        }
    }

    /** Saves the sheet's three values to the global `user_media` row in one launch. */
    fun onSavePersonal(rating: Double?, isLiked: Boolean, review: String?) {
        val target = _uiState.value.ratingTarget ?: return
        val media = target.toSummary()
        viewModelScope.launch {
            details.setRating(media, rating)
            details.setLiked(media, isLiked)
            details.setReview(media, review)
            _uiState.update { it.copy(ratingTarget = null) }
        }
    }

    fun onRemoveRequest(entry: LibraryEntry) = _uiState.update { it.copy(pendingRemoval = entry) }

    fun onRemoveDismiss() = _uiState.update { it.copy(pendingRemoval = null) }

    /**
     * Removes the row by clearing the state behind it: off the watchlist, unwatched, or unrated —
     * whichever list is open. Nothing is deleted from the library.
     */
    fun onRemoveConfirm() {
        val entry = _uiState.value.pendingRemoval ?: return
        val kind = _uiState.value.kind
        val media = entry.toSummary()
        viewModelScope.launch {
            when (kind) {
                PinnedListKind.WATCHLIST -> details.setInWatchlist(media, false)
                PinnedListKind.WATCHED -> details.setWatched(media, false)
                PinnedListKind.RATED -> details.setRating(media, null)
            }
            _uiState.update {
                it.copy(pendingRemoval = null, feedback = PinnedListFeedback.Removed(entry.title))
            }
        }
    }

    fun onFeedbackShown() = _uiState.update { it.copy(feedback = null) }
}
