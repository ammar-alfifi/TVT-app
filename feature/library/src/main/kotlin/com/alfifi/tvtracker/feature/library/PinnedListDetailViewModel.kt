package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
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
 * never a copy stored for this screen. The ratings hub additionally owns the episodes category:
 * an episode is scored through the same per-episode write the details screen uses.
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
    private var boundCategory: RatedCategory? = null
    private var streamJob: Job? = null
    private var episodesJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.viewMode.collect { mode -> _uiState.update { it.copy(viewMode = mode) } }
        }
    }

    /**
     * Binds the screen to one pinned list; repeated calls with the same kind/category are a no-op.
     *
     * [category] is null for the ratings hub (the three-category entry screen) and for every
     * other pinned list. The profile and a hub row pass a category to open that one list directly.
     */
    fun bind(kind: PinnedListKind, category: RatedCategory? = null) {
        if (boundKind == kind && boundCategory == category && streamJob?.isActive == true) return
        boundKind = kind
        boundCategory = category
        _uiState.update { state ->
            state.copy(
                kind = kind,
                loading = true,
                loadError = false,
                ratingTarget = null,
                ratingTargetEpisode = null,
                pendingRemoval = null,
                pendingRemovalEpisode = null,
                episodes = if (kind == PinnedListKind.RATED) state.episodes else emptyList(),
                episodesLoading = kind == PinnedListKind.RATED || kind == PinnedListKind.WATCHED,
                watchedEpisodes = if (kind == PinnedListKind.WATCHED) {
                    state.watchedEpisodes
                } else {
                    emptyList()
                },
                episodeDateTarget = null,
                ratedCategory = category,
            )
        }
        streamJob?.cancel()
        episodesJob?.cancel()
        streamJob = viewModelScope.launch { collectTitles(kind) }
        episodesJob = bindEpisodes(kind)
    }

    /** The title stream of one pinned list; every kind maps to its own repository query. */
    private suspend fun collectTitles(kind: PinnedListKind) {
        val source: Flow<List<LibraryEntry>> = when (kind) {
            PinnedListKind.WATCHLIST -> library.observeWatchlist(null)
            PinnedListKind.WATCHED -> library.observeWatched(null)
            PinnedListKind.RATED -> library.observeRated()
            PinnedListKind.LIKED -> library.observeLiked()
        }
        source.catch { error ->
            if (error is CancellationException) throw error
            _uiState.update { it.copy(loadError = true, loading = false) }
        }.collect { entries ->
            _uiState.update { it.copy(entries = entries, loading = false) }
        }
    }

    /** The episode stream, only for the two lists that own episodes. */
    private fun bindEpisodes(kind: PinnedListKind): Job? = when (kind) {
        PinnedListKind.RATED -> viewModelScope.launch { collectRatedEpisodes() }
        PinnedListKind.WATCHED -> viewModelScope.launch { collectWatchedEpisodes() }
        else -> null
    }

    private suspend fun collectRatedEpisodes() {
        library.observeRatedEpisodes().catch { error ->
            if (error is CancellationException) throw error
            _uiState.update { it.copy(episodesLoading = false) }
        }.collect { episodes ->
            _uiState.update { it.copy(episodes = episodes, episodesLoading = false) }
        }
    }

    private suspend fun collectWatchedEpisodes() {
        library.observeWatchedEpisodes().catch { error ->
            if (error is CancellationException) throw error
            _uiState.update { it.copy(episodesLoading = false) }
        }.collect { episodes ->
            _uiState.update { it.copy(watchedEpisodes = episodes, episodesLoading = false) }
        }
    }

    /** Retry after a failed Room stream. */
    fun onRetry() {
        val kind = _uiState.value.kind
        val category = _uiState.value.ratedCategory
        boundKind = null
        boundCategory = null
        bind(kind, category)
    }

    fun onKindFilter(kind: MediaKind?) = _uiState.update { it.copy(kindFilter = kind) }

    /** Switches «تمت المشاهدة» between films, series and episodes. */
    fun onWatchedCategory(category: WatchedCategory) =
        _uiState.update { it.copy(watchedCategory = category) }

    /** Opens the date picker of one watched episode. */
    fun onEpisodeDateOpen(episode: WatchedEpisode) =
        _uiState.update { it.copy(episodeDateTarget = episode) }

    fun onEpisodeDateDismiss() = _uiState.update { it.copy(episodeDateTarget = null) }

    /**
     * Moves one episode's viewing to the picked day.
     *
     * The log used to hide every episode of a series marked complete, so its date could not be
     * corrected anywhere; the watched list owns every episode row and writes the same flag.
     */
    fun onEpisodeDateChange(watchedAt: Long) {
        val episode = _uiState.value.episodeDateTarget ?: return
        viewModelScope.launch {
            library.setWatchLogDate(episode.toLogEntry(), watchedAt)
            _uiState.update { it.copy(episodeDateTarget = null) }
        }
    }

    fun onWatchedEpisodeRemove(episode: WatchedEpisode) {
        viewModelScope.launch { library.removeWatchLogEntry(episode.toLogEntry()) }
    }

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

    /** Opens the episode's own sheet from the row's menu. */
    fun onEpisodeRatingOpen(episode: RatedEpisode) =
        _uiState.update { it.copy(ratingTargetEpisode = episode) }

    fun onEpisodeRatingDismiss() = _uiState.update { it.copy(ratingTargetEpisode = null) }

    /** Saves the episode sheet's score, like and review through the global episode write. */
    fun onSaveEpisodePersonal(rating: Double?, isLiked: Boolean, review: String?) {
        val target = _uiState.value.ratingTargetEpisode ?: return
        viewModelScope.launch {
            writeEpisodeFeedback(target, rating, isLiked, review)
            _uiState.update { it.copy(ratingTargetEpisode = null) }
        }
    }

    fun onRemoveRequest(entry: LibraryEntry) = _uiState.update { it.copy(pendingRemoval = entry) }

    fun onRemoveDismiss() = _uiState.update { it.copy(pendingRemoval = null) }

    fun onEpisodeRemoveRequest(episode: RatedEpisode) =
        _uiState.update { it.copy(pendingRemovalEpisode = episode) }

    fun onEpisodeRemoveDismiss() = _uiState.update { it.copy(pendingRemovalEpisode = null) }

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
                PinnedListKind.LIKED -> details.setLiked(media, false)
            }
            _uiState.update {
                it.copy(pendingRemoval = null, feedback = PinnedListFeedback.Removed(entry.title))
            }
        }
    }

    /**
     * Clearing an episode's score keeps the rest of the record — the episode stays watched and its
     * review and like survive, exactly as «إزالة التقييم» behaves on a title.
     */
    fun onEpisodeRemoveConfirm() {
        val episode = _uiState.value.pendingRemovalEpisode ?: return
        viewModelScope.launch {
            writeEpisodeFeedback(
                episode = episode,
                rating = null,
                isLiked = episode.isLiked,
                review = episode.review,
            )
            _uiState.update {
                it.copy(
                    pendingRemovalEpisode = null,
                    feedback = PinnedListFeedback.EpisodeRemoved,
                )
            }
        }
    }

    private suspend fun writeEpisodeFeedback(
        episode: RatedEpisode,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        // A score needs its show's title and artwork to stay legible here: keeping the library row
        // in step is the same write the details screen performs when an episode is first scored.
        if (rating != null && episode.showTitle.isNotBlank()) {
            details.rememberTitle(episode.toSummary())
        }
        details.setEpisodeFeedback(
            showId = episode.showId,
            mediaType = episode.mediaType,
            seasonNumber = episode.season,
            episodeNumber = episode.episode,
            episodeId = episode.episodeId,
            title = episode.episodeTitle,
            rating = rating,
            isLiked = isLiked,
            review = review,
        )
    }

    fun onFeedbackShown() = _uiState.update { it.copy(feedback = null) }

    /** The same row shape the watch log writes, so one repository method owns both surfaces. */
    private fun WatchedEpisode.toLogEntry(): WatchLogEntry = WatchLogEntry(
        mediaId = showId,
        mediaType = mediaType,
        title = showTitle(),
        posterPath = null,
        stillPath = stillPath,
        season = season,
        episode = episode,
        episodeTitle = title,
        watchedAt = watchedAt ?: 0L,
    )

    private fun WatchedEpisode.showTitle(): String =
        _uiState.value.entries
            .firstOrNull { it.mediaId == showId && it.mediaType == mediaType }
            ?.title
            .orEmpty()
}
