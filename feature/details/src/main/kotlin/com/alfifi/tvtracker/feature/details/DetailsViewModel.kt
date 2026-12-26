package com.alfifi.tvtracker.feature.details

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.common.preference.EpisodeRatingPromptSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Details screen state holder. The cached aggregate is observed continuously (offline-first) while
 * the personal state (watchlist/like/rating/review + episode progress) streams from Room.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LargeClass") // one screen's state holder.
class DetailsViewModel @Inject constructor(
    private val repository: DetailsRepository,
    private val ratings: RatingsRepository,
    private val contentFilter: ContentFilterSettings,
    private val customPosters: CustomPosterRepository,
    private val posterFiles: PosterFileStore,
    private val imageChoices: ImageChoicesRepository,
    private val ratingPromptSettings: EpisodeRatingPromptSettings,
    private val preferencesSource: AppPreferencesSource,
    private val spoilerSource: SpoilerProtectionSource,
    private val spoilerSettings: SpoilerProtectionSettings,
    private val clock: Clock,
) : ViewModel() {

    /** Outcome of the artwork picker, consumed once by the screen's snackbar. */
    enum class PosterEvent { Saved, Failed, Reset }

    /** Outcome of a whole-series completion/undo, consumed once by the screen's snackbar. */
    enum class SeriesEvent { Completed, Uncompleted, Failed }

    /**
     * Outcome of an episode write, consumed once by the screen's snackbar.
     *
     * [count] is the number of episodes in the write, [season]/[episode] the first of them, and
     * [undoable] says whether the change can be reversed exactly: a mark can (clear it again), an
     * unmark cannot — its original dates are gone, so a reverse write would stamp today.
     */
    sealed interface EpisodeEvent {
        data class Changed(
            val season: Int,
            val episode: Int,
            val count: Int,
            val watched: Boolean,
            val undoable: Boolean,
            /** The exact write this snackbar acknowledges; undo reverses this one. */
            val write: EpisodeWrite? = null,
        ) : EpisodeEvent

        data object Failed : EpisodeEvent

        /** The episode is not cached and the season could not be fetched. */
        data object Offline : EpisodeEvent

        /** The episode's rating/like/review was stored — the sheet closes silently otherwise. */
        data class FeedbackSaved(val undoable: Boolean) : EpisodeEvent

        /**
         * The title's rating/like/review was stored. The replaced values travel with the event so
         * the snackbar can offer «تراجع» and the view model can put them back.
         */
        data class TitleFeedbackSaved(
            val previousRating: Double?,
            val previousLiked: Boolean,
            val previousReview: String?,
        ) : EpisodeEvent
    }

    /**
     * Outcome of a title-level personal write, consumed once by the screen's snackbar.
     *
     * Each variant carries what the write replaced, captured before it: the snackbar offers
     * «تراجع» and the view model puts the captured value back exactly, so reversing a toggle
     * cannot turn into a second, different write.
     */
    sealed interface TitleEvent {
        data class WatchlistChanged(val previous: Boolean) : TitleEvent

        /**
         * The title's watched flag was written. The undo restores both the flag and its date:
         * `setWatched` clears the date with the flag and stamps today without one, so putting
         * the flag back alone would lose when the title was actually watched.
         */
        data class WatchStatusChanged(
            val previousWatched: Boolean,
            val previousWatchedAt: Long?,
        ) : TitleEvent

        /**
         * One episode's watch date moved. [previousWatchedAt] is null only for an imported row
         * that never carried a date; no write path can clear a date while keeping the mark, so
         * the snackbar then shows the message without an undo that would do nothing.
         */
        data class EpisodeWatchDateChanged(
            val episode: EpisodeItem,
            val previousWatchedAt: Long?,
        ) : TitleEvent

        data object Failed : TitleEvent
    }

    /**
     * The title's feedback before the last write, plus the values that write set, kept for the
     * snackbar's undo action: undo restores a field only while it still holds the written
     * value, so a newer change to another field is never overwritten by an old undo.
     */
    private class TitleFeedback(
        val rating: Double?,
        val isLiked: Boolean,
        val review: String?,
        val writtenRating: Double?,
        val writtenLiked: Boolean,
        val writtenReview: String?,
    )

    /** One episode's feedback, plus what it replaced so «تراجع» can put it back. */
    private class EpisodeFeedback(
        val episode: EpisodeItem,
        val rating: Double?,
        val isLiked: Boolean,
        val review: String?,
        val previousRating: Double?,
        val previousLiked: Boolean,
        val previousReview: String?,
    )

    /** One reversible write, carried by its own event so undo can never aim at a later write. */
    data class EpisodeWrite(val marks: List<EpisodeMark>, val watched: Boolean)

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private val _posterEvents = MutableSharedFlow<PosterEvent>(extraBufferCapacity = 1)
    val posterEvents: SharedFlow<PosterEvent> = _posterEvents.asSharedFlow()

    private val _seriesEvents = MutableSharedFlow<SeriesEvent>(extraBufferCapacity = 1)
    val seriesEvents: SharedFlow<SeriesEvent> = _seriesEvents.asSharedFlow()

    private val _episodeEvents = MutableSharedFlow<EpisodeEvent>(extraBufferCapacity = 16)
    val episodeEvents: SharedFlow<EpisodeEvent> = _episodeEvents.asSharedFlow()

    private val _titleEvents = MutableSharedFlow<TitleEvent>(extraBufferCapacity = 1)
    val titleEvents: SharedFlow<TitleEvent> = _titleEvents.asSharedFlow()

    private var lastWrite: EpisodeWrite? = null

    private var lastFeedback: EpisodeFeedback? = null

    /** The title's feedback before its last save; the snackbar's undo restores this snapshot. */
    private var lastTitleFeedback: TitleFeedback? = null

    /**
     * A watch write whose toast was suppressed because the rating sheet became its acknowledgement.
     * Dismissing that sheet without saving must not leave the mark unacknowledged.
     */
    private val pendingAcknowledgment = mutableMapOf<String, List<EpisodeMark>>()

    private fun ackKey(season: Int, episode: Int): String = "$season:$episode"

    private var loadJob: Job? = null
    private var bulkJob: Job? = null
    private var posterChoicesKey: String? = null
    private var posterChoicesJob: Job? = null

    /** Latest global spoiler preference and per-series choices, folded into every state write. */
    private var spoilerGlobal: Boolean = false
    private var spoilerOverrides: Map<Long, Boolean> = emptyMap()

    /**
     * Whether the first episode-states emission and the initial season choice have happened.
     * The initial season must wait for the states: the next-up hole is derived from them, and
     * choosing blind (the first season) is exactly the hunt spoiler protection exists to remove.
     */
    private var episodeStatesArrived: Boolean = false
    private var spoilerGlobalArrived: Boolean = false
    private var spoilerOverridesArrived: Boolean = false
    private var initialSeasonResolved: Boolean = false

    /** Completed when the opening season is settled, so the ratings matrix can order itself by it. */
    private var initialSeasonSignal = CompletableDeferred<Unit>()

    /** Idempotent: re-entering the same title keeps the existing collectors. */
    fun load(mediaType: String, mediaId: Long) {
        val current = _uiState.value
        if (loadJob?.isActive == true && current.mediaType == mediaType && current.mediaId == mediaId) return
        loadJob?.cancel()
        bulkJob?.cancel()
        posterChoicesJob?.cancel()
        // Per-title bookkeeping: the matrix job and the «already asked» season set belong to the
        // title that was open. Left behind, the second title asked for nothing (every season was
        // still in the set) and a job from the first one painted its scores into the new grid.
        matrixRatingsJob?.cancel()
        matrixRatingsJob = null
        ratingsRequested.clear()
        lastWrite = null
        lastFeedback = null
        lastTitleFeedback = null
        pendingAcknowledgment.clear()
        posterChoicesKey = null
        episodeStatesArrived = false
        spoilerGlobalArrived = false
        spoilerOverridesArrived = false
        initialSeasonResolved = false
        initialSeasonSignal = CompletableDeferred()
        _uiState.value = DetailsUiState(mediaType = mediaType, mediaId = mediaId, loading = true).withDerived()
        loadJob = viewModelScope.launch {
            launch { observeDetails(mediaType, mediaId) }
            launch { observeUserState(mediaId, mediaType) }
            launch { observeEpisodeStates(mediaId) }
            launch { observeCustomPoster(mediaType, mediaId) }
            launch { observeSpoilerProtection() }
            refresh(force = false)
        }
    }

    fun onRetry() {
        val current = _uiState.value
        if (loadJob?.isActive != true && current.mediaId != 0L) {
            // The collectors died with the job: refresh alone would never restart them.
            load(current.mediaType, current.mediaId)
            return
        }
        viewModelScope.launch { refresh(force = true) }
    }

    fun onSelectSeason(seasonNumber: Int) {
        // The user's own pick outranks the initial-season rule: never yank the screen away later.
        markInitialSeasonResolved()
        updateState { it.copy(selectedSeason = seasonNumber) }
        val mediaId = _uiState.value.mediaId
        viewModelScope.launch { loadSeason(mediaId, seasonNumber) }
    }

    private var watchlistJob: Job? = null
    private var watchStatusJob: Job? = null
    private val episodeWriteKeys = mutableSetOf<String>()

    fun onToggleWatchlist() {
        if (watchlistJob?.isActive == true) return
        val details = _uiState.value.details ?: return
        // Captured before the write: Room re-emits the row after it, so reading the state
        // inside the launch would already see the value being replaced.
        val previous = _uiState.value.watchlist
        watchlistJob = viewModelScope.launch {
            try {
                repository.setInWatchlist(details.toSummary(), !previous)
                _titleEvents.emit(TitleEvent.WatchlistChanged(previous = previous))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /** Puts the watchlist flag back — the snackbar's undo action. */
    fun onUndoWatchlist(previous: Boolean) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            try {
                repository.setInWatchlist(details.toSummary(), previous)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /** Opens the title's feedback sheet; the sheet edits rating, favorite and review together. */
    fun onOpenTitleRating() {
        updateState { it.copy(titleRatingOpen = true) }
    }

    /** Closes the title sheet without writing; the hero keeps the stored values. */
    fun onDismissTitleRating() {
        updateState { it.copy(titleRatingOpen = false) }
    }

    /** Saves the title sheet's whole record in one launch, then offers «تراجع» on the snackbar. */
    fun onSaveTitleFeedback(rating: Double?, isLiked: Boolean, review: String?) {
        val details = _uiState.value.details ?: return
        val media = details.toSummary()
        // Captured before the writes: Room re-emits the row after each column, so reading the
        // state inside the launch would already see the values being replaced.
        val previous = _uiState.value.userState
        updateState { it.copy(titleRatingOpen = false) }
        viewModelScope.launch {
            // One transactional write for the sheet's three columns: no half-saved record.
            runCatchingCancellable {
                repository.setPersonal(media, rating, isLiked, review)
            }.onSuccess {
                val snapshot = TitleFeedback(
                    rating = previous?.userRating,
                    isLiked = previous?.isLiked == true,
                    review = previous?.review,
                    writtenRating = rating,
                    writtenLiked = isLiked,
                    writtenReview = review,
                )
                lastTitleFeedback = snapshot
                _episodeEvents.emit(
                    EpisodeEvent.TitleFeedbackSaved(
                        previousRating = snapshot.rating,
                        previousLiked = snapshot.isLiked,
                        previousReview = snapshot.review,
                    ),
                )
            }.onFailure { _episodeEvents.emit(EpisodeEvent.Failed) }
        }
    }

    /**
     * Puts back only the fields this write changed and nobody touched since: a field that
     * moved again meanwhile (a like tapped after the sheet, say) keeps its newer value
     * instead of being overwritten by this undo's snapshot.
     */
    fun onUndoTitleFeedback() {
        val previous = lastTitleFeedback ?: return
        val details = _uiState.value.details ?: return
        lastTitleFeedback = null
        val current = _uiState.value.userState
        val rating = if (current?.userRating == previous.writtenRating) {
            previous.rating
        } else {
            current?.userRating
        }
        val liked = if ((current?.isLiked == true) == previous.writtenLiked) {
            previous.isLiked
        } else {
            current?.isLiked == true
        }
        val review = if (current?.review == previous.writtenReview) {
            previous.review
        } else {
            current?.review
        }
        viewModelScope.launch {
            runCatchingCancellable {
                repository.setPersonal(details.toSummary(), rating, liked, review)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _episodeEvents.emit(EpisodeEvent.Failed)
            }
        }
    }

    fun onToggleWatchStatus() {
        // One flight at a time, like the watchlist toggle: two fast taps used to capture the
        // same «previous» value and write it twice instead of toggling back.
        if (watchStatusJob?.isActive == true) return
        val details = _uiState.value.details ?: return
        // Captured before the write: the flag and its date are what the undo must put back.
        val userState = _uiState.value.userState
        val previousWatched = userState?.isWatched == true
        val previousWatchedAt = userState?.watchedAt
        watchStatusJob = viewModelScope.launch {
            try {
                repository.setWatched(details.toSummary(), !previousWatched)
                _titleEvents.emit(
                    TitleEvent.WatchStatusChanged(
                        previousWatched = previousWatched,
                        previousWatchedAt = previousWatchedAt,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /** Puts the watched flag and its date back — the snackbar's undo action. */
    fun onUndoWatchStatus(previousWatched: Boolean, previousWatchedAt: Long?) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            try {
                repository.setWatched(
                    details.toSummary(),
                    watched = previousWatched,
                    watchedAt = previousWatchedAt,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /**
     * Completes a series in one action: downloads every regular season, marks every episode with
     * [watchedAt], then marks the title. Used both for finishing a series and for recording a show
     * watched years ago — the same date flows into every episode and the single log entry.
     */
    fun onCompleteSeries(watchedAt: Long) {
        val details = _uiState.value.details ?: return
        if (!details.isSeries || _uiState.value.bulkWorking) return
        val seasons = details.seasons.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
        bulkJob?.cancel()
        // Set synchronously: a second tap in the same frame must already see the guard.
        updateState {
            it.copy(
                bulkWorking = true,
                bulkDone = 0,
                bulkTotal = seasons.size,
                bulkUncompleting = false,
            )
        }
        bulkJob = viewModelScope.launch {
            try {
                repository.rememberTitle(details.toSummary())
                val marks = mutableListOf<EpisodeMark>()
                seasons.forEachIndexed { index, summary ->
                    val season = _uiState.value.seasons[summary.seasonNumber]
                        ?: repository.season(details.mediaId, summary.seasonNumber)
                    val states = _uiState.value.episodeStates[summary.seasonNumber].orEmpty()
                    // Episodes watched earlier keep their own date; only the gaps take the
                    // completion date. Finishing a series must not rewrite its history.
                    marks += season.episodes
                        .filter { states[it.episodeNumber]?.isWatched != true }
                        .map { it.toMark(season.episodes.size) }
                    updateState { it.copy(bulkDone = index + 1) }
                }
                // One transaction for the whole history: a failure leaves no half-finished series.
                repository.setEpisodesWatched(
                    showId = details.mediaId,
                    mediaType = details.mediaType,
                    episodes = marks,
                    watched = true,
                    watchedAt = watchedAt,
                )
                repository.setWatched(details.toSummary(), watched = true, watchedAt = watchedAt)
                _seriesEvents.emit(SeriesEvent.Completed)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _seriesEvents.emit(SeriesEvent.Failed)
            } finally {
                updateState { it.copy(bulkWorking = false) }
            }
        }
    }

    /**
     * Finishes the series at the title level only: the flag and its date, no episode rows.
     *
     * The default finish path — «أنهيتُه» must never fabricate a viewing history for episodes
     * nobody recorded. Marking every episode too stays an explicit choice in the completion
     * dialog, which routes to [onCompleteSeries] instead.
     */
    fun onFinishSeriesTitle(watchedAt: Long) {
        val details = _uiState.value.details ?: return
        if (!details.isSeries || _uiState.value.bulkWorking) return
        viewModelScope.launch {
            try {
                repository.setWatched(details.toSummary(), watched = true, watchedAt = watchedAt)
                _seriesEvents.emit(SeriesEvent.Completed)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _seriesEvents.emit(SeriesEvent.Failed)
            }
        }
    }

    /**
     * Undoes a title-level finish: clears the flag only. Watched episodes, their dates and
     * ratings stay exactly as they are — the mirror image of [onFinishSeriesTitle].
     */
    fun onUncompleteSeriesTitleOnly() {
        val details = _uiState.value.details ?: return
        if (!details.isSeries || _uiState.value.bulkWorking) return
        viewModelScope.launch {
            try {
                repository.setWatched(details.toSummary(), watched = false)
                _seriesEvents.emit(SeriesEvent.Uncompleted)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _seriesEvents.emit(SeriesEvent.Failed)
            }
        }
    }

    /** Clears the title and every watched episode, preserving episode ratings. */
    fun onUncompleteSeries() {
        val details = _uiState.value.details ?: return
        if (!details.isSeries || _uiState.value.bulkWorking) return
        bulkJob?.cancel()
        updateState {
            it.copy(bulkWorking = true, bulkDone = 0, bulkTotal = 0, bulkUncompleting = true)
        }
        bulkJob = viewModelScope.launch {
            try {
                val watched = repository.observeEpisodeStates(details.mediaId)
                    .first()
                    .filter { it.isWatched }
                updateState { it.copy(bulkTotal = watched.size) }
                repository.setEpisodesWatched(
                    showId = details.mediaId,
                    mediaType = details.mediaType,
                    episodes = watched.map {
                        EpisodeMark(season = it.seasonNumber, number = it.episodeNumber)
                    },
                    watched = false,
                )
                updateState { it.copy(bulkDone = watched.size) }
                repository.setWatched(details.toSummary(), watched = false)
                _seriesEvents.emit(SeriesEvent.Uncompleted)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _seriesEvents.emit(SeriesEvent.Failed)
            } finally {
                updateState { it.copy(bulkWorking = false) }
            }
        }
    }

    /** Marks the season with today's date — the everyday action, without asking for a date. */
    fun onMarkSeasonWatchedToday(seasonNumber: Int) {
        onMarkSeasonWatched(seasonNumber, clock.millis())
    }

    /** Marks the season's still-unwatched episodes with [watchedAt] (today or a past date). */
    fun onMarkSeasonWatched(seasonNumber: Int, watchedAt: Long) {
        val details = _uiState.value.details ?: return
        val cached = _uiState.value.seasons[seasonNumber]
        if (cached != null) {
            markSeason(details, cached, seasonNumber, watchedAt)
            return
        }
        // The action can arrive for a season this screen never opened; load it instead of
        // silently doing nothing.
        viewModelScope.launch {
            val season = try {
                repository.season(details.mediaId, seasonNumber)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _episodeEvents.emit(EpisodeEvent.Offline)
                return@launch
            }
            updateState { it.copy(seasons = it.seasons + (seasonNumber to season)) }
            markSeason(details, season, seasonNumber, watchedAt)
        }
    }

    /** Clears every watched episode of the season; ratings are preserved. */
    fun onUnmarkSeasonWatched(seasonNumber: Int) {
        val details = _uiState.value.details ?: return
        val season = _uiState.value.seasons[seasonNumber] ?: return
        unmarkSeason(details, season, seasonNumber)
    }

    private fun markSeason(
        details: MediaDetails,
        season: SeasonDetails,
        seasonNumber: Int,
        watchedAt: Long,
    ) {
        val states = _uiState.value.episodeStates[seasonNumber].orEmpty()
        // An air date never gates a write: an announced episode is a row the user can record, and
        // the row itself says it has not aired yet.
        val targets = season.episodes.filter { states[it.episodeNumber]?.isWatched != true }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val marks = targets.map { it.toMark(season.episodes.size) }
            if (writeEpisodes(details, marks, watched = true, watchedAt = watchedAt, rememberTitle = true)) {
                recordWrite(marks, watched = true)
                completeIfAllWatched(details)
            }
        }
    }

    /** Clears the season's watched episodes. Not undoable: their original dates are gone. */
    private fun unmarkSeason(
        details: MediaDetails,
        season: SeasonDetails,
        seasonNumber: Int,
    ) {
        val states = _uiState.value.episodeStates[seasonNumber].orEmpty()
        val targets = season.episodes.filter { states[it.episodeNumber]?.isWatched == true }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val marks = targets.map { it.toMark(season.episodes.size) }
            if (writeEpisodes(details, marks, watched = false)) {
                recordWrite(marks, watched = false, undoable = false)
            }
        }
    }

    /**
     * Marking the final unwatched episode completes the series without a second action. The
     * completion date is today; the explicit "finish series" action remains the way to choose a
     * different date. A series already completed is left untouched.
     *
     * The count comes from Room, not from [DetailsUiState.watchedEpisodes]: that state is fed by a
     * flow which may or may not have caught up with the batch just written, and adding a guess on
     * top of it completes a series one episode early.
     */
    private suspend fun completeIfAllWatched(details: MediaDetails) {
        // Never short-circuit on the UI's `watched` copy: after an unmark reopens the series that
        // copy can still say «watched» for a frame, and skipping here left a fully watched series
        // unflagged in «متابعة المشاهدة». The repository decides from Room's count and keeps an
        // existing completion date untouched.
        // Best-effort follow-up to a write that already succeeded: the caller still has to
        // confirm (or prompt for) that write, so a failure here must never escape and lose
        // the confirmation — or take the screen's scope down with it. Real cancellation
        // still propagates via [runCatchingCancellable].
        runCatchingCancellable {
            repository.completeIfAllEpisodesWatched(details.toSummary(), details.regularEpisodeTotal())
        }
    }

    /** Copies the picked image locally, then makes it this title's poster everywhere. */
    fun onCustomPosterPicked(uri: Uri) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            val stored = posterFiles.store(details.mediaType, details.mediaId, uri)
            if (stored == null) {
                _posterEvents.emit(PosterEvent.Failed)
            } else {
                storeCustomPoster(stored, localCopy = true)
            }
        }
    }

    /** Applies one of the title's TMDB posters; it is already a full remote URL. */
    fun onCustomPosterSelected(url: String) {
        if (url.isBlank()) return
        storeCustomPoster(url, localCopy = false)
    }

    /** Drops the custom image and restores the TMDB poster. */
    fun onClearCustomPoster() {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            runCatchingCancellable {
                customPosters.clearPoster(details.mediaType, details.mediaId)
            }.onSuccess { previous ->
                posterFiles.delete(previous)
                _posterEvents.emit(PosterEvent.Reset)
            }.onFailure {
                _posterEvents.emit(PosterEvent.Failed)
            }
        }
    }

    /** Loads the title's TMDB posters the first time the picker opens (retries after a failure). */
    fun loadPosterChoices() {
        val details = _uiState.value.details ?: return
        val key = customPosterKey(details.mediaType, details.mediaId)
        if (posterChoicesKey == key && !_uiState.value.posterChoicesFailed) return
        posterChoicesKey = key
        posterChoicesJob?.cancel()
        updateState { it.copy(posterChoicesLoading = true, posterChoicesFailed = false) }
        posterChoicesJob = viewModelScope.launch {
            runCatchingCancellable { imageChoices.posters(details.mediaType, details.mediaId) }
                .onSuccess { choices ->
                    updateState {
                        it.copy(
                            posterChoicesLoading = false,
                            posterChoices = choices,
                            posterChoicesFailed = false,
                        )
                    }
                }
                .onFailure {
                    updateState {
                        it.copy(posterChoicesLoading = false, posterChoicesFailed = true)
                    }
                }
        }
    }

    fun retryPosterChoices() {
        posterChoicesKey = null
        loadPosterChoices()
    }

    private fun storeCustomPoster(url: String, localCopy: Boolean) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            runCatchingCancellable {
                customPosters.setPoster(details.mediaType, details.mediaId, url)
            }.onSuccess { previous ->
                posterFiles.delete(previous)
                _posterEvents.emit(PosterEvent.Saved)
            }.onFailure {
                if (localCopy) posterFiles.delete(url)
                _posterEvents.emit(PosterEvent.Failed)
            }
        }
    }

    private suspend fun observeCustomPoster(mediaType: String, mediaId: Long) {
        customPosters.overrides.collect { overrides ->
            updateState {
                it.copy(customPosterUrl = overrides[customPosterKey(mediaType, mediaId)])
            }
        }
    }

    /**
     * Folds the global spoiler preference and the per-series choices into the state. Each stream
     * re-runs [updateState] so the resolved protection flips live — including while this screen
     * is already open — without refetching anything.
     */
    private suspend fun observeSpoilerProtection() {
        coroutineScope {
            launch {
                preferencesSource.preferences.collect { prefs ->
                    spoilerGlobal = prefs.spoilerProtection
                    spoilerGlobalArrived = true
                    updateState { it }
                    resolveInitialSeasonIfNeeded()
                }
            }
            launch {
                spoilerSource.overrides.collect { overrides ->
                    spoilerOverrides = overrides
                    spoilerOverridesArrived = true
                    updateState { it }
                    resolveInitialSeasonIfNeeded()
                }
            }
        }
    }

    /**
     * Picks the opening season once the facts exist: the next-up season while spoiler protection
     * is effective (so recording never starts with a season switch), the first season otherwise
     * — the behaviour the screen always had. Runs from every stream that can complete the
     * picture (details, episode states, spoiler choice) and only until it has answered.
     */
    private fun resolveInitialSeasonIfNeeded() {
        val target = initialSeasonTarget() ?: return
        val state = _uiState.value
        val details = state.details ?: return
        markInitialSeasonResolved()
        if (target != state.selectedSeason) {
            updateState { it.copy(selectedSeason = target) }
        }
        viewModelScope.launch { loadSeason(details.mediaId, target) }
    }

    /**
     * The season to open on, or null while any input stream has not spoken yet: resolving before
     * the spoiler streams arrive would pick the first season under a protection that is about to
     * turn on. A non-series settles the question without a target.
     */
    private fun initialSeasonTarget(): Int? {
        val inputsReady = listOf(
            episodeStatesArrived,
            spoilerGlobalArrived,
            spoilerOverridesArrived,
        ).all { it }
        val state = _uiState.value
        val details = state.details
        val resumed = if (state.spoilerProtection) state.nextUp?.seasonNumber else null
        val blocked = initialSeasonResolved || !inputsReady
        return when {
            blocked || details == null -> null
            !details.isSeries -> {
                markInitialSeasonResolved()
                null
            }

            // Specials never open the screen: the first regular season is the opening one.
            else -> resumed ?: details.seasons.firstOrNull { it.seasonNumber > 0 }?.seasonNumber
                ?: details.seasons.firstOrNull()?.seasonNumber
        }
    }

    /** Settles the opening-season question once, and releases anyone waiting on it. */
    private fun markInitialSeasonResolved() {
        initialSeasonResolved = true
        initialSeasonSignal.complete(Unit)
    }

    /** Writes this series' own spoiler choice; it outranks the global preference from the next emission. */
    fun onSetSpoilerOverride(protect: Boolean) {
        val mediaId = _uiState.value.mediaId
        if (mediaId == 0L) return
        viewModelScope.launch {
            runCatchingCancellable { spoilerSettings.setOverride(mediaId, protect) }
                .onFailure { _titleEvents.emit(TitleEvent.Failed) }
        }
    }

    /** Drops this series' own choice so the global preference decides again. */
    fun onClearSpoilerOverride() {
        val mediaId = _uiState.value.mediaId
        if (mediaId == 0L) return
        viewModelScope.launch {
            runCatchingCancellable { spoilerSettings.clearOverride(mediaId) }
                .onFailure { _titleEvents.emit(TitleEvent.Failed) }
        }
    }

    fun onToggleEpisodeWatch(episode: EpisodeItem) {
        val key = ackKey(episode.seasonNumber, episode.episodeNumber)
        if (!episodeWriteKeys.add(key)) return
        val details = _uiState.value.details ?: run {
            episodeWriteKeys.remove(key)
            return
        }
        val previous = _uiState.value.episodeStates[episode.seasonNumber]
            ?.get(episode.episodeNumber)
        val watched = previous?.isWatched ?: false
        val seasonTotal = _uiState.value.seasons[episode.seasonNumber]
            ?.let { loaded -> loaded.numbers.size.takeIf { it > 0 } ?: loaded.episodes.size }
        viewModelScope.launch {
            try {
                val marks = listOf(episode.toMark(seasonTotal))
                if (!writeEpisodes(details, marks, watched = !watched, rememberTitle = !watched)) {
                    return@launch
                }
                if (watched) {
                    // Reversing an unmark would have to invent a date; offer the message, no undo.
                    recordWrite(marks, watched = false, undoable = false)
                    return@launch
                }
                completeIfAllWatched(details)
                val prompting = promptForEpisodeRating(
                    episode,
                    alreadyRated = previous?.userRating != null,
                    marks = marks,
                )
                // The sheet is the acknowledgement when it opens; otherwise the row needs a reply
                // (and a way back) or the tap feels like it did nothing.
                if (!prompting) recordWrite(marks, watched = true)
            } finally {
                episodeWriteKeys.remove(key)
            }
        }
    }

    /**
     * The post-watch question, offered once per episode and only when the user has not rated it
     * already. Bulk writes (season/series) never trigger it: a prompt per episode belongs to the
     * single-episode action, not to a backfill.
     */
    private suspend fun promptForEpisodeRating(
        episode: EpisodeItem,
        alreadyRated: Boolean,
        marks: List<EpisodeMark> = emptyList(),
    ): Boolean {
        if (!alreadyRated) {
            // A failed settings read must not lose the watch write's confirmation either:
            // treat it as «not enabled» so the caller records the write. Cancellation
            // still propagates out of runCatchingCancellable.
            val promptEnabled = runCatchingCancellable {
                ratingPromptSettings.isPromptEnabled()
            }.getOrDefault(false)
            if (promptEnabled) {
                if (marks.isNotEmpty()) {
                    pendingAcknowledgment[ackKey(episode.seasonNumber, episode.episodeNumber)] = marks
                }
                updateState { it.copy(ratingSheetEpisode = episode) }
                return true
            }
        }
        return false
    }

    /** Opens the episode's sheet from the row menu, whether or not the prompt is enabled. */
    fun onEditEpisodeRating(episode: EpisodeItem) {
        updateState { it.copy(ratingSheetEpisode = episode) }
    }

    /**
     * Closes the sheet without writing; the next watch may ask again. If the sheet was standing in
     * for a watch write's confirmation, that write gets its toast now — dismissing a question must
     * not erase the only sign that the tap did something.
     */
    fun onDismissRatingSheet() {
        val sheet = _uiState.value.ratingSheetEpisode
        val pending = sheet?.let {
            pendingAcknowledgment.remove(ackKey(it.seasonNumber, it.episodeNumber))
        }
        updateState { it.copy(ratingSheetEpisode = null) }
        if (pending != null) recordWrite(pending, watched = true)
    }

    /** Saves the episode sheet's whole record and closes the prompt. */
    fun onSaveEpisodeFeedback(
        episode: EpisodeItem,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        // The saved-toast answers for the watch write the sheet was standing in for.
        pendingAcknowledgment.remove(ackKey(episode.seasonNumber, episode.episodeNumber))
        updateState { it.copy(ratingSheetEpisode = null) }
        writeEpisodeFeedback(episode, rating, isLiked, review)
    }

    private fun writeEpisodeFeedback(
        episode: EpisodeItem,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        val details = _uiState.value.details ?: return
        val previous = _uiState.value.episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
        viewModelScope.launch {
            runCatchingCancellable {
                // The show's title and artwork make a rated (or liked, or reviewed) episode legible
                // outside this screen: «تقييماتي» reads them from the library row, which may not exist.
                repository.rememberTitle(details.toSummary())
                writeFeedback(details, episode, rating, isLiked, review)
            }.onSuccess {
                lastFeedback = EpisodeFeedback(
                    episode = episode,
                    rating = rating,
                    isLiked = isLiked,
                    review = review,
                    previousRating = previous?.userRating,
                    previousLiked = previous?.isLiked == true,
                    previousReview = previous?.review,
                )
                _episodeEvents.emit(EpisodeEvent.FeedbackSaved(undoable = true))
            }.onFailure { _episodeEvents.emit(EpisodeEvent.Failed) }
        }
    }

    private suspend fun writeFeedback(
        details: MediaDetails,
        episode: EpisodeItem,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = repository.setEpisodeFeedback(
        showId = details.mediaId,
        mediaType = details.mediaType,
        seasonNumber = episode.seasonNumber,
        episodeNumber = episode.episodeNumber,
        episodeId = episode.episodeId,
        title = episode.name,
        rating = rating,
        isLiked = isLiked,
        review = review,
    )

    /**
     * Puts back only the fields this write changed and nobody touched since, exactly like
     * [onUndoTitleFeedback]: a field re-edited meanwhile keeps its newer value.
     */
    fun onUndoEpisodeFeedback() {
        val write = lastFeedback ?: return
        val details = _uiState.value.details ?: return
        lastFeedback = null
        val episode = write.episode
        val current = _uiState.value.episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
        val rating = if (current?.userRating == write.rating) write.previousRating else current?.userRating
        val liked = if ((current?.isLiked == true) == write.isLiked) {
            write.previousLiked
        } else {
            current?.isLiked == true
        }
        val review = if (current?.review == write.review) write.previousReview else current?.review
        viewModelScope.launch {
            runCatchingCancellable {
                writeFeedback(
                    details = details,
                    episode = episode,
                    rating = rating,
                    isLiked = liked,
                    review = review,
                )
            }.onFailure { _episodeEvents.emit(EpisodeEvent.Failed) }
        }
    }

    /**
     * Marks every episode up to and including [episode] as watched (Trakt's "Watched until here").
     *
     * The marks are collected first — a season this screen never opened is fetched, not skipped —
     * and written in one transaction, so a mid-way failure leaves the history untouched instead of
     * half-marked.
     */
    fun onWatchUntil(episode: EpisodeItem) {
        val state = _uiState.value
        val details = state.details ?: return
        viewModelScope.launch {
            // Trakt's meaning: everything before this episode, not just this season's rows.
            // From a specials episode (season 0) the sweep covers only the specials up to it:
            // regular seasons are never implied by a special, and vice versa.
            val seasons = details.seasons
                .filter { season ->
                    if (episode.seasonNumber == 0) {
                        season.seasonNumber == 0
                    } else {
                        season.seasonNumber > 0 && season.seasonNumber <= episode.seasonNumber
                    }
                }
                .sortedBy { it.seasonNumber }
            val marks = mutableListOf<EpisodeMark>()
            seasons.forEach { summary ->
                // A season this screen never opened has to be fetched first, and the store can
                // refuse: the action leaves quietly instead of taking the screen down with it —
                // the same guard onMarkSeasonWatched uses for its own fetch.
                val season = state.seasons[summary.seasonNumber]
                    ?: try {
                        repository.season(details.mediaId, summary.seasonNumber)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        _episodeEvents.emit(EpisodeEvent.Offline)
                        return@launch
                    }
                val watchedStates = _uiState.value.episodeStates[summary.seasonNumber].orEmpty()
                season.episodes
                    .filter {
                        summary.seasonNumber < episode.seasonNumber ||
                            it.episodeNumber <= episode.episodeNumber
                    }
                    .filter { watchedStates[it.episodeNumber]?.isWatched != true }
                    .forEach { marks += it.toMark(season.episodes.size) }
            }
            if (marks.isEmpty()) return@launch
            if (writeEpisodes(details, marks, watched = true, rememberTitle = true)) {
                recordWrite(marks, watched = true)
                // Reaching the last episode this way finishes the series, exactly like marking it
                // by hand does.
                completeIfAllWatched(details)
            }
        }
    }

    /**
     * Moves one watched episode's date — the history is the user's record, so a mark made today
     * for an episode seen last week can be corrected without unmarking and re-marking it.
     */
    fun onEpisodeWatchDate(episode: EpisodeItem, watchedAt: Long) {
        // Captured before the write: Room re-emits the row after it, so reading the state
        // inside the launch would already see the date being replaced.
        val previousWatchedAt = _uiState.value.episodeStates[episode.seasonNumber]
            ?.get(episode.episodeNumber)
            ?.watchedAt
        viewModelScope.launch {
            try {
                writeEpisodeWatchDate(episode, watchedAt)
                _titleEvents.emit(
                    TitleEvent.EpisodeWatchDateChanged(
                        episode = episode,
                        previousWatchedAt = previousWatchedAt,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /** Writes the episode's previous date back — the snackbar's undo action. */
    fun onUndoEpisodeWatchDate(episode: EpisodeItem, previousWatchedAt: Long?) {
        viewModelScope.launch {
            try {
                writeEpisodeWatchDate(episode, previousWatchedAt)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _titleEvents.emit(TitleEvent.Failed)
            }
        }
    }

    /** The single write path a date move and its undo both take, watched flag kept set. */
    private suspend fun writeEpisodeWatchDate(episode: EpisodeItem, watchedAt: Long?) {
        val details = _uiState.value.details ?: return
        repository.setEpisodeWatched(
            showId = details.mediaId,
            mediaType = details.mediaType,
            seasonNumber = episode.seasonNumber,
            episodeNumber = episode.episodeNumber,
            episodeId = episode.episodeId,
            title = episode.name,
            watched = true,
            watchedAt = watchedAt,
            stillPath = episode.stillPath,
        )
    }

    /** One tap on the next-up card: marks the episode the card names. */
    fun onMarkNextEpisode() {
        val details = _uiState.value.details ?: return
        val next = _uiState.value.nextUp ?: return
        viewModelScope.launch {
            // The card can name an episode of a season that was never opened; fetch it instead of
            // silently doing nothing.
            val season = _uiState.value.seasons[next.seasonNumber]
                ?: runCatchingCancellable { repository.season(details.mediaId, next.seasonNumber) }
                    .onSuccess { loaded ->
                        updateState { it.copy(seasons = it.seasons + (next.seasonNumber to loaded)) }
                    }
                    .getOrNull()
            val episode = season?.episodes?.firstOrNull { it.episodeNumber == next.episodeNumber }
            if (episode == null) {
                _episodeEvents.emit(EpisodeEvent.Offline)
                return@launch
            }
            val marks = listOf(episode.toMark(season.episodes.size))
            if (!writeEpisodes(details, marks, watched = true, rememberTitle = true)) return@launch
            completeIfAllWatched(details)
            // Watching an episode is also the moment to say what you thought of it — the same
            // invitation the row gives, because the card must not be a shortcut past it.
            val alreadyRated = _uiState.value.episodeStates[episode.seasonNumber]
                ?.get(episode.episodeNumber)
                ?.userRating != null
            if (!promptForEpisodeRating(episode, alreadyRated, marks)) {
                recordWrite(marks, watched = true)
            }
        }
    }

    /** Reverses the episode write its own snackbar acknowledged. */
    fun onUndoEpisodeWrite(write: EpisodeWrite? = lastWrite) {
        val write = write ?: return
        val details = _uiState.value.details ?: return
        lastWrite = null
        viewModelScope.launch {
            // The follow-up lives inside the same guarded block: left outside, a failed
            // read/write there threw out of the launch and crashed the screen — and ran
            // even when the undo write itself had already failed.
            runCatchingCancellable {
                repository.setEpisodesWatched(
                    showId = details.mediaId,
                    mediaType = details.mediaType,
                    episodes = write.marks,
                    watched = !write.watched,
                )
                // A mark that finished the series also wrote the title's flag; taking the mark back
                // must not leave the show looking complete.
                if (write.watched && completionLost(details)) {
                    repository.setWatched(details.toSummary(), watched = false)
                }
            }.onFailure { _episodeEvents.emit(EpisodeEvent.Failed) }
        }
    }

    /** True when the title is flagged watched but the stored episodes no longer reach the end. */
    private suspend fun completionLost(details: MediaDetails): Boolean {
        val total = details.regularEpisodeTotal().takeIf { it > 0 } ?: 0
        return total > 0 &&
            _uiState.value.watched &&
            repository.watchedEpisodeCount(details.mediaId) < total
    }

    /**
     * One episode write, reported instead of thrown: a failed write must not take the screen down,
     * and the user has to hear about it either way.
     */
    private suspend fun writeEpisodes(
        details: MediaDetails,
        marks: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long? = null,
        rememberTitle: Boolean = false,
    ): Boolean = runCatchingCancellable {
        if (rememberTitle) repository.rememberTitle(details.toSummary())
        repository.setEpisodesWatched(
            showId = details.mediaId,
            mediaType = details.mediaType,
            episodes = marks,
            watched = watched,
            watchedAt = watchedAt,
        )
    }.onFailure {
        _episodeEvents.emit(EpisodeEvent.Failed)
    }.isSuccess

    private fun recordWrite(marks: List<EpisodeMark>, watched: Boolean, undoable: Boolean = true) {
        val first = marks.firstOrNull() ?: return
        val write = if (undoable) EpisodeWrite(marks, watched) else null
        lastWrite = write
        _episodeEvents.tryEmit(
            EpisodeEvent.Changed(
                season = first.season,
                episode = first.number,
                count = marks.size,
                watched = watched,
                undoable = undoable,
                write = write,
            ),
        )
    }

    private suspend fun observeDetails(mediaType: String, mediaId: Long) {
        repository.observeDetails(mediaType, mediaId).collect { details ->
            updateState { state ->
                state.copy(
                    details = details,
                    loading = state.loading && details == null,
                    // Decided synchronously from the cached aggregate: waiting for the
                    // network refresh left adult content visible for seconds on a slow fetch.
                    blocked = details?.let { it.isAdult && contentFilter.hideAdult.value } ?: false,
                )
            }
            resolveInitialSeasonIfNeeded()
        }
    }

    private suspend fun observeUserState(mediaId: Long, mediaType: String) {
        repository.observeUserState(mediaId, mediaType).collect { userState ->
            updateState { it.copy(userState = userState) }
        }
    }

    private suspend fun observeEpisodeStates(showId: Long) {
        repository.observeEpisodeStates(showId).collect { states ->
            episodeStatesArrived = true
            val grouped = states.groupBy(
                keySelector = { it.seasonNumber },
                valueTransform = { it.episodeNumber to it },
            ).mapValues { (_, values) -> values.toMap() }
            updateState { state ->
                // A change in season 9 must not change the identity of season 1's map: the ratings
                // views key their `remember` on those maps, and a fresh copy invalidated all of
                // them. Identical episodes reuse the previous map.
                val previous = state.episodeStates
                val stable = grouped.mapValues { (season, episodes) ->
                    previous[season]?.takeIf { it == episodes } ?: episodes
                }
                if (stable == previous) state else state.copy(episodeStates = stable)
            }
            resolveInitialSeasonIfNeeded()
        }
    }

    /**
     * Every state write goes through here, so [DetailsUiState.withDerived] runs once per change
     * instead of on each read inside a composable. The values are keyed on `details`,
     * `episodeStates`, `seasons` and `userState` by construction.
     */
    private inline fun updateState(transform: (DetailsUiState) -> DetailsUiState) {
        _uiState.update { state ->
            val derived = transform(state).withDerived()
            // The one protection decision (override over global, behind the started and
            // finished gates) is resolved here and nowhere else, so every spoiler branch
            // reads the same answer. The finished gate reads the same regular-spine count
            // (season > 0 only) as completion everywhere else: unwatched specials keep nothing alive.
            // While the next unwatched episode has not aired yet, that answer narrows to stills
            // and overviews only: the full scope (scores, hero, summaries) stands down until
            // the episode the user is waiting for actually exists to watch.
            //
            // Until the three input streams have spoken, the answer is «protected»: the
            // defaults (global off, no overrides, no watched episodes) would otherwise leak
            // the overview/cast/hero unblurred for the first frames of every open and then
            // snap shut — the protection breaking visually on each visit.
            val inputsReady = episodeStatesArrived && spoilerGlobalArrived && spoilerOverridesArrived
            val chosen = if (inputsReady) {
                SpoilerInsights.effectiveSpoilerProtection(
                    global = spoilerGlobal,
                    override = spoilerOverrides[derived.mediaId],
                    watchedEpisodes = derived.watchedEpisodes,
                    totalEpisodes = derived.details?.regularEpisodeTotal() ?: 0,
                )
            } else {
                true
            }
            val nextUnaired = SpoilerInsights.nextEpisodeUnaired(
                nextUp = derived.nextUp,
                loadedSeasons = derived.seasons,
                now = clock.millis(),
            )
            derived.copy(
                spoilerProtection = chosen && !nextUnaired,
                spoilerVisualProtection = chosen,
                spoilerOverride = spoilerOverrides[derived.mediaId],
            )
        }
    }

    private suspend fun refresh(force: Boolean) {
        // An explicit refresh is the only gesture that may ask the store again for a season.
        if (force) ratingsRequested.clear()
        updateState { it.copy(refreshing = true) }
        val state = _uiState.value
        val details = repository.refreshDetails(state.mediaType, state.mediaId, force = force)
        // Adult protection: never render an adult-flagged title while the filter is on (§5.3).
        if (details != null && details.isAdult && contentFilter.hideAdult.value) {
            updateState { it.copy(refreshing = false, loading = false, error = false, blocked = true) }
            return
        }
        updateState {
            it.copy(
                refreshing = false,
                loading = false,
                error = details == null,
                // A successful answer lifts a block an earlier (stale) answer had raised.
                blocked = false,
            )
        }
        // Three independent blocks, three coroutines. They used to share one: a slow parents-guide
        // answer held the season and the whole ratings matrix behind it for as long as it took.
        if (details != null) {
            viewModelScope.launch { loadParentsGuide(details.externalIds?.imdbId) }
            if (details.isSeries) {
                // The opening season is resolved from the collected streams (states, spoiler
                // choice), never blind here: refresh may win the race against the states flow.
                // The matrix orders its requests by that season, so it waits for the settlement
                // instead of launching in plain season order behind it.
                resolveInitialSeasonIfNeeded()
                _uiState.value.selectedSeason?.let { season ->
                    viewModelScope.launch { loadSeason(details.mediaId, season, force = force) }
                }
                if (initialSeasonResolved) {
                    loadMatrixRatings(details)
                } else {
                    viewModelScope.launch {
                        initialSeasonSignal.await()
                        if (_uiState.value.mediaId == details.mediaId) loadMatrixRatings(details)
                    }
                }
            }
        }
    }

    private suspend fun loadParentsGuide(imdbId: String?) {
        if (imdbId.isNullOrBlank()) return
        updateState { it.copy(parentsGuideImdbId = imdbId) }
        val guide = runCatchingCancellable { repository.parentsGuide(imdbId) }.getOrNull() ?: return
        updateState { it.copy(parentsGuide = guide) }
    }

    /**
     * Loads a season once per screen visit; [force] is the explicit refresh path, so a season TMDB
     * extended since the cache was written can be brought up to date without leaving the screen.
     */
    private suspend fun loadSeason(mediaId: Long, seasonNumber: Int, force: Boolean = false) {
        if (!force && _uiState.value.seasons.containsKey(seasonNumber)) return
        updateState {
            it.copy(
                seasonLoading = true,
                seasonError = if (it.selectedSeason == seasonNumber) false else it.seasonError,
            )
        }
        runCatchingCancellable { repository.season(mediaId, seasonNumber, force) }
            .onSuccess { season ->
                updateState {
                    it.copy(
                        seasons = it.seasons + (seasonNumber to season),
                        seasonLoading = if (it.selectedSeason == seasonNumber) false else it.seasonLoading,
                        seasonError = if (it.selectedSeason == seasonNumber) false else it.seasonError,
                        // A season that lands as ratings-unavailable retracts any scores the
                        // matrix already published for it before the verdict was known:
                        // they are numbered by the store, the rows by TMDB.
                        episodeRatings = if (season.ratingsUnavailable) {
                            it.episodeRatings - seasonNumber
                        } else {
                            it.episodeRatings
                        },
                    )
                }
                _uiState.value.details?.externalIds?.imdbId?.let { imdbId ->
                    loadEpisodeRatings(imdbId, seasonNumber, mediaId)
                }
            }
            .onFailure { error ->
                if (error is CancellationException) throw error
                updateState {
                    it.copy(
                        seasonLoading = if (it.selectedSeason == seasonNumber) false else it.seasonLoading,
                        // Only the season on screen announces its failure: a background
                        // season that cannot load must not blank the one being watched.
                        seasonError = if (it.selectedSeason == seasonNumber) true else it.seasonError,
                    )
                }
            }
    }

    /** «إعادة المحاولة» under a season that failed to load: ask the store again, forced. */
    fun onRetrySeason() {
        val state = _uiState.value
        val seasonNumber = state.selectedSeason ?: return
        viewModelScope.launch { loadSeason(state.mediaId, seasonNumber, force = true) }
    }

    /**
     * Matrix fill-in (MODIFICATIONS §4.4): the ratings grid shows every season, so each season's
     * IMDb ratings are fetched sequentially in the background (Room-cached, cheap on re-entry) and
     * merged into the state as they arrive.
     */
    private var matrixRatingsJob: Job? = null

    /**
     * Seasons whose ratings were already asked for while this screen is open.
     *
     * The selected season is loaded by [loadSeason] and the matrix asks for every season, so without
     * this the same season went out twice. It is cleared on an explicit refresh, which is the one
     * gesture that means «ask again».
     */
    private val ratingsRequested = ConcurrentHashMap.newKeySet<Int>()

    /**
     * Fills the matrix for every season at once.
     *
     * Each season is its own request, so they run [MATRIX_CONCURRENCY] at a time instead of one
     * after another: an eight-season show takes the length of its slowest season, not their sum,
     * and a season the store cannot answer no longer holds the rest back.
     */
    private fun loadMatrixRatings(details: MediaDetails) {
        val imdbId = details.externalIds?.imdbId ?: return
        if (matrixRatingsJob?.isActive == true) return
        matrixRatingsJob = viewModelScope.launch {
            // The season on screen is asked for first, then the rest in order: the selected one is
            // what the user is looking at, so it must paint before the seasons nobody opened.
            val selected = _uiState.value.selectedSeason
            val seasons = details.seasons
                .filter { it.seasonNumber > 0 }
                .map { it.seasonNumber }
                .sortedWith(compareBy({ it != selected }, { it }))
                .filter { _uiState.value.episodeRatings[it] == null }
            val gate = Semaphore(MATRIX_CONCURRENCY)
            coroutineScope {
                seasons.forEach { seasonNumber ->
                    launch { gate.withPermit { loadEpisodeRatings(imdbId, seasonNumber, details.mediaId) } }
                }
            }
        }
    }

    /**
     * IMDb episode ratings for a season.
     *
     * Stored ratings are published first, then the network answer replaces them: a cached season
     * paints with the row it belongs to. [RATINGS_TIMEOUT_MS] bounds a cold season, which also covers
     * the TMDB episode-id bridge that runs when the stats store has no index for the show.
     *
     * One request per season per visit: the selected season is loaded by [loadSeason] and the matrix
     * asks for every season, so the guard is what keeps that from going out twice. An explicit
     * refresh clears it, which is the one gesture that means «ask again».
     */
    @Suppress("ReturnCount") // a guard, a failure exit and the success path.
    private suspend fun loadEpisodeRatings(imdbId: String, seasonNumber: Int, mediaId: Long) {
        // The season fell back to TMDB's numbering while the scores are numbered by the store:
        // drawing them would attach a score to another episode. Nothing is painted and nothing
        // is requested, so a later re-seal can still fill the season. When the season has not
        // been opened yet this check cannot see the verdict — that side of the race is closed
        // where the season lands (loadSeason drops any scores already published for it, and
        // publishRatings refuses to paint under a known-unavailable season), so the state
        // always settles on the safe side without serializing ratings behind season loads.
        if (_uiState.value.seasons[seasonNumber]?.ratingsUnavailable == true) return
        if (!ratingsRequested.add(seasonNumber)) return
        // The stored details payload already knows how many episodes the season has. Handing it
        // down is what lets a fully stored season skip the network entirely: the spine is the
        // canonical list, so its size answers «is the cache complete?».
        val expectedEpisodeCount = _uiState.value.details
            ?.seasons
            ?.firstOrNull { it.seasonNumber == seasonNumber }
            ?.numbers
            ?.size
            ?.takeIf { it > 0 }
        val cached = runCatchingCancellable { ratings.cachedEpisodeRatings(imdbId, seasonNumber) }
            .getOrDefault(emptyMap())
        if (cached.isNotEmpty() && _uiState.value.episodeRatings[seasonNumber] == null) {
            publishRatings(mediaId, seasonNumber, cached)
        }
        // A timeout is a failed answer, not a cancellation of this screen: withTimeout
        // throws TimeoutCancellationException, which runCatchingCancellable would otherwise
        // rethrow (it is a CancellationException) and skip the failure announcement below —
        // and, in the matrix's coroutineScope, cancel every other season with it. Catch it
        // specifically and fall through to the null/failure path; a genuinely cancelled
        // scope (no longer active) still propagates.
        val fresh = try {
            runCatchingCancellable {
                withTimeout(RATINGS_TIMEOUT_MS) {
                    ratings.episodeRatings(imdbId, seasonNumber, mediaId, expectedEpisodeCount)
                }
            }.getOrNull()
        } catch (error: TimeoutCancellationException) {
            if (!currentCoroutineContext().isActive) throw error
            null
        }
        if (fresh == null) {
            // The failure is announced, and the guard entry stays: the concurrent matrix asked for
            // the same seasons and must not send this one out twice. The sheet's retry button is
            // what clears the guard (onRetryEpisodeRatings); without that, the network stays dead.
            publishRatingsFailure(mediaId, seasonNumber)
            return
        }
        // The failure flag belongs to the request, so only a successful answer may clear it.
        publishRatingsSuccess(mediaId, seasonNumber)
        // Merged, not replaced: an answer that covers fewer episodes must not erase stored ones.
        if (fresh.isNotEmpty()) publishRatings(mediaId, seasonNumber, cached + fresh)
    }

    /**
     * Sends the seasons the ratings sheet could not answer out again. Removing them from
     * [ratingsRequested] is what makes the retry real: the guard in [loadEpisodeRatings] would
     * otherwise return at its first line and the network would stay dead.
     */
    fun onRetryEpisodeRatings() {
        val state = _uiState.value
        val details = state.details
        val imdbId = details?.externalIds?.imdbId
        val failed = state.episodeRatingsFailedSeasons
        if (details != null && imdbId != null && failed.isNotEmpty()) {
            ratingsRequested.removeAll(failed)
            viewModelScope.launch {
                failed.sorted().forEach { seasonNumber ->
                    loadEpisodeRatings(imdbId, seasonNumber, details.mediaId)
                }
            }
        }
    }

    /** Publishes only while the screen still holds the title the answer was asked for. */
    private fun publishRatings(mediaId: Long, seasonNumber: Int, ratingsMap: Map<Int, RatingValue>) {
        updateState { state ->
            if (state.mediaId != mediaId || state.episodeRatings[seasonNumber] == ratingsMap ||
                state.seasons[seasonNumber]?.ratingsUnavailable == true
            ) {
                state
            } else {
                state.copy(episodeRatings = state.episodeRatings + (seasonNumber to ratingsMap))
            }
        }
    }

    /**
     * Announces a season the network could not answer, so the ratings sheet can say so and offer a
     * retry. Stored ratings already painted for it stay on screen (offline-first).
     */
    private fun publishRatingsFailure(mediaId: Long, seasonNumber: Int) {
        updateState { state ->
            if (state.mediaId != mediaId) {
                state
            } else {
                state.copy(
                    episodeRatingsFailedSeasons = state.episodeRatingsFailedSeasons + seasonNumber,
                )
            }
        }
    }

    /** Only a successful answer clears the season's failure flag. */
    private fun publishRatingsSuccess(mediaId: Long, seasonNumber: Int) {
        updateState { state ->
            if (state.mediaId != mediaId || seasonNumber !in state.episodeRatingsFailedSeasons) {
                state
            } else {
                state.copy(
                    episodeRatingsFailedSeasons = state.episodeRatingsFailedSeasons - seasonNumber,
                )
            }
        }
    }

    /**
     * The mark a write carries. [seasonTotal] is the season's episode count as the screen knows it.
     */
    private fun EpisodeItem.toMark(seasonTotal: Int?) = EpisodeMark(
        season = seasonNumber,
        number = episodeNumber,
        episodeId = episodeId,
        title = name,
        seasonTotal = seasonTotal,
        stillPath = stillPath,
    )

    private companion object {
        /** Season requests in flight at once: the whole matrix lands in one round-trip each. */
        const val MATRIX_CONCURRENCY = 5

        /**
         * A cold season needs the store, the TMDB episode-id bridge and one shard; stored rows paint
         * before this budget starts, so it only bounds how long the blank cells can stay blank.
         */
        const val RATINGS_TIMEOUT_MS = 12_000L
    }
}
