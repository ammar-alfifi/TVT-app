package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.feature.library.data.PinnedListPreferences
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A personal write on a pinned list, reported to the screen so it can offer «تراجع». */
sealed interface PinnedListWriteEvent {
    /** A row's like was flipped; the undo restores [previousLiked] on that title. */
    data class LikeSaved(
        val mediaId: Long,
        val mediaType: String,
        val previousLiked: Boolean,
    ) : PinnedListWriteEvent

    /**
     * A row's sheet was saved; the undo restores the three values it replaced on [media].
     *
     * The prior values travel with the event itself, like [LikeSaved]: rapid saves queue their
     * snackbars, and a field-held «previous» would restore the *last* save's values when the
     * user undoes the *first* one on screen.
     */
    data class PersonalSaved(
        val media: MediaSummary,
        val rating: Double?,
        val liked: Boolean,
        val review: String?,
    ) : PinnedListWriteEvent

    /**
     * An episode's sheet was saved; the undo restores the three values it replaced on [episode].
     *
     * The prior values travel with the event itself, like [PersonalSaved]: rapid saves queue
     * their snackbars, and a field-held «previous» would restore the *last* save's values when
     * the user undoes the *first* one on screen.
     */
    data class EpisodePersonalSaved(
        val episode: RatedEpisode,
        val rating: Double?,
        val liked: Boolean,
        val review: String?,
    ) : PinnedListWriteEvent
}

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
    appPreferences: com.alfifi.tvtracker.core.common.preference.AppPreferencesSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PinnedListDetailUiState())
    val uiState: StateFlow<PinnedListDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                appPreferences.preferences
                    .map { it.includeDonghuaInAnime }
                    .distinctUntilChanged()
                    .collect { donghua ->
                        _uiState.update { it.copy(includeDonghuaInAnime = donghua) }
                    }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                // A broken preference stream leaves classification at its default (Japanese only).
            }
        }
    }

    private val _writeEvents = MutableSharedFlow<PinnedListWriteEvent>(extraBufferCapacity = 1)
    val writeEvents: SharedFlow<PinnedListWriteEvent> = _writeEvents.asSharedFlow()

    /**
     * Per-stream failure flags: `loadError` is their union. One stream recovering must not
     * clear the other's failure (the episodes stream used to erase a titles failure and
     * leave an empty centre instead of the retry).
     */
    private var titlesFailed: Boolean = false
    private var episodesFailed: Boolean = false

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
        titlesFailed = false
        episodesFailed = false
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
                episodesLoading = kind == PinnedListKind.RATED,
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
            titlesFailed = true
            _uiState.update { it.copy(loadError = true, loading = false) }
        }.collect { entries ->
            titlesFailed = false
            _uiState.update {
                it.copy(entries = entries, loading = false, loadError = episodesFailed)
            }
        }
    }

    /** The episode stream, only for the two lists that own episodes. */
    private fun bindEpisodes(kind: PinnedListKind): Job? = when (kind) {
        PinnedListKind.RATED -> viewModelScope.launch { collectRatedEpisodes() }
        else -> null
    }

    private suspend fun collectRatedEpisodes() {
        library.observeRatedEpisodes().catch { error ->
            if (error is CancellationException) throw error
            // Same failure contract as the title stream: the hub and the EPISODES category must
            // offer a retry instead of drawing zero.
            episodesFailed = true
            _uiState.update { it.copy(episodesLoading = false, loadError = true) }
        }.collect { episodes ->
            episodesFailed = false
            _uiState.update {
                it.copy(episodes = episodes, episodesLoading = false, loadError = titlesFailed)
            }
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

    /** «أنمي فقط» over the stored classification inputs — fully offline (Card 7). */
    fun onAnimeOnlyToggle() = _uiState.update { it.copy(animeOnly = !it.animeOnly) }

    /** Switches «تمت المشاهدة» between all works, films and series. */
    fun onWatchedCategory(category: WatchedCategory) =
        _uiState.update { it.copy(watchedCategory = category) }

    fun onSort(sort: PinnedSort) = _uiState.update { it.copy(sort = sort) }

    /** Flips between the rich rows (default) and the poster grid; the choice is remembered. */
    fun onViewModeToggle() {
        val next = when (_uiState.value.viewMode) {
            PinnedListViewMode.ROWS -> PinnedListViewMode.GRID
            PinnedListViewMode.GRID -> PinnedListViewMode.ROWS
        }
        _uiState.update { it.copy(viewMode = next) }
        // Guarded like the browse save: a corrupt pinned_list_prefs must not crash the screen
        // from an uncaught launch (the optimistic state already moved).
        viewModelScope.launch { runCatchingCancellable { preferences.setViewMode(next) } }
    }

    fun onRatingOpen(entry: LibraryEntry) = _uiState.update { it.copy(ratingTarget = entry) }

    fun onRatingDismiss() = _uiState.update { it.copy(ratingTarget = null) }

    /** Flips the like and offers «تراجع» with the value it replaced. */
    fun onToggleLike(entry: LibraryEntry) {
        viewModelScope.launch {
            // Read the row fresh inside the launch: the tapped copy can be stale by the
            // time a second tap lands, and writing its negation twice un-flips nothing.
            val current = _uiState.value.entries
                .firstOrNull { it.mediaId == entry.mediaId && it.mediaType == entry.mediaType }
                ?: entry
            if (!writeOrFail { details.setLiked(current.toSummary(), !current.isLiked) }) return@launch
            _writeEvents.emit(
                PinnedListWriteEvent.LikeSaved(
                    mediaId = current.mediaId,
                    mediaType = current.mediaType,
                    previousLiked = current.isLiked,
                ),
            )
        }
    }

    /**
     * Puts the like back — the snackbar's undo action.
     *
     * The target comes from the event itself, not a side field: rapid flips queue their
     * snackbars, and a field-held «previous» would restore the last flip's value when the
     * user undoes the first one on screen.
     */
    fun onUndoLike(mediaId: Long, mediaType: String, previousLiked: Boolean) {
        val current = _uiState.value.entries
            .firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType } ?: return
        viewModelScope.launch {
            writeOrFail { details.setLiked(current.toSummary(), previousLiked) }
        }
    }

    /**
     * Saves the sheet's three values to the global `user_media` row in one launch, then offers
     * «تراجع» with the values they replaced. They are captured before the writes: Room re-emits
     * the row after each column, so the live state is already the new one by the time undo shows.
     */
    fun onSavePersonal(rating: Double?, isLiked: Boolean, review: String?) {
        val target = _uiState.value.ratingTarget ?: return
        val media = target.toSummary()
        // The payload travels with the event, so this snackbar's undo restores this save's
        // prior values even if a later save lands while it is still on screen.
        val previous = PinnedListWriteEvent.PersonalSaved(
            media = media,
            rating = target.userRating,
            liked = target.isLiked,
            review = target.review,
        )
        viewModelScope.launch {
            // A failure keeps the sheet open and says so, so the user retries instead of reading
            // a «saved» that never reached Room.
            val saved = writeOrFail {
                details.setPersonal(media, rating, isLiked, review)
            }
            if (!saved) return@launch
            _writeEvents.emit(previous)
            _uiState.update { it.copy(ratingTarget = null) }
        }
    }

    /**
     * Puts the sheet's previous rating, like and review back — the snackbar's undo action.
     *
     * The values come from the event itself, not a side field: rapid saves queue their
     * snackbars, and a field-held «previous» would restore the *last* save's values when the
     * user undoes the *first* one on screen.
     */
    fun onUndoPersonal(previous: PinnedListWriteEvent.PersonalSaved) {
        viewModelScope.launch {
            writeOrFail {
                details.setPersonal(previous.media, previous.rating, previous.liked, previous.review)
            }
        }
    }

    /** Opens the episode's own sheet from the row's menu. */
    fun onEpisodeRatingOpen(episode: RatedEpisode) =
        _uiState.update { it.copy(ratingTargetEpisode = episode) }

    fun onEpisodeRatingDismiss() = _uiState.update { it.copy(ratingTargetEpisode = null) }

    /**
     * Saves the episode sheet's score, like and review through the global episode write, then
     * offers «تراجع» with the values they replaced — the same contract as the title sheet. A
     * failure keeps the sheet open and reports itself instead of announcing a save.
     */
    fun onSaveEpisodePersonal(rating: Double?, isLiked: Boolean, review: String?) {
        val target = _uiState.value.ratingTargetEpisode ?: return
        // Captured before the write: the episodes flow re-emits the row after it. The payload
        // travels with the event, so this snackbar's undo restores this save's prior values even
        // if a later save lands while it is still on screen.
        val previous = PinnedListWriteEvent.EpisodePersonalSaved(
            episode = target,
            rating = target.rating,
            liked = target.isLiked,
            review = target.review,
        )
        viewModelScope.launch {
            if (!writeOrFail { writeEpisodeFeedback(target, rating, isLiked, review) }) {
                return@launch
            }
            _writeEvents.emit(previous)
            _uiState.update { it.copy(ratingTargetEpisode = null) }
        }
    }

    /**
     * Puts the episode sheet's previous rating, like and review back — the snackbar's undo.
     *
     * The values come from the event itself, not a side field: rapid saves queue their
     * snackbars, and a field-held «previous» would restore the *last* save's values when the
     * user undoes the *first* one on screen.
     */
    fun onUndoEpisodePersonal(previous: PinnedListWriteEvent.EpisodePersonalSaved) {
        viewModelScope.launch {
            writeOrFail {
                writeEpisodeFeedback(
                    episode = previous.episode,
                    rating = previous.rating,
                    isLiked = previous.liked,
                    review = previous.review,
                )
            }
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
            // «أُزيل» only follows a write Room accepted; a failure keeps the row and says so.
            val removed = writeOrFail {
                when (kind) {
                    PinnedListKind.WATCHLIST -> details.setInWatchlist(media, false)
                    PinnedListKind.WATCHED -> details.setWatched(media, false)
                    PinnedListKind.RATED -> details.setRating(media, null)
                    PinnedListKind.LIKED -> details.setLiked(media, false)
                }
            }
            if (!removed) return@launch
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
            val removed = writeOrFail {
                writeEpisodeFeedback(
                    episode = episode,
                    rating = null,
                    isLiked = episode.isLiked,
                    review = episode.review,
                )
            }
            if (!removed) return@launch
            _uiState.update {
                it.copy(
                    pendingRemovalEpisode = null,
                    feedback = PinnedListFeedback.EpisodeRemoved,
                )
            }
        }
    }

    /**
     * Runs one personal write, reporting [PinnedListFeedback.WriteFailed] instead of taking the
     * screen down. A success snackbar only ever follows a write Room actually accepted.
     */
    private suspend fun writeOrFail(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        _uiState.update { it.copy(feedback = PinnedListFeedback.WriteFailed) }
        false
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

    private fun WatchedEpisode.showTitle(): String =
        _uiState.value.entries
            .firstOrNull { it.mediaId == showId && it.mediaType == mediaType }
            ?.title
            .orEmpty()
}
