package com.alfifi.tvtracker.feature.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Details screen state holder. The cached aggregate is observed continuously (offline-first) while
 * the personal state (watchlist/like/rating/review + episode progress) streams from Room.
 */
@HiltViewModel
@Suppress("TooManyFunctions")
class DetailsViewModel @Inject constructor(
    private val repository: DetailsRepository,
    private val notifications: NotificationRepository,
    private val ratings: RatingsRepository,
    private val contentFilter: ContentFilterSettings,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** Idempotent: re-entering the same title keeps the existing collectors. */
    fun load(mediaType: String, mediaId: Long, language: String = "ar") {
        val current = _uiState.value
        if (loadJob != null && current.mediaType == mediaType && current.mediaId == mediaId) return
        loadJob?.cancel()
        _uiState.value = DetailsUiState(mediaType = mediaType, mediaId = mediaId, loading = true)
        loadJob = viewModelScope.launch {
            launch { observeDetails(mediaType, mediaId, language) }
            launch { observeUserState(mediaId, mediaType) }
            launch { observeEpisodeStates(mediaId) }
            launch { observeSubscription(mediaId, mediaType) }
            refresh(force = false)
        }
    }

    fun onRetry() {
        viewModelScope.launch { refresh(force = true) }
    }

    fun onSelectSeason(seasonNumber: Int) {
        _uiState.update { it.copy(selectedSeason = seasonNumber) }
        val mediaId = _uiState.value.mediaId
        viewModelScope.launch { loadSeason(mediaId, seasonNumber) }
    }

    fun onToggleWatchlist() {
        val details = _uiState.value.details ?: return
        val next = !_uiState.value.watchlist
        viewModelScope.launch { repository.setInWatchlist(details.toSummary(), next) }
    }

    fun onToggleLike() {
        val details = _uiState.value.details ?: return
        val next = !_uiState.value.liked
        viewModelScope.launch { repository.setLiked(details.toSummary(), next) }
    }

    fun onToggleWatchStatus() {
        val details = _uiState.value.details ?: return
        val next = !_uiState.value.watched
        viewModelScope.launch { repository.setWatched(details.toSummary(), next) }
    }

    /** Subscribes/unsubscribes this title for season and episode notifications. */
    fun onToggleSubscription() {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            notifications.toggleSubscription(
                media = details.toSummary(),
                seasonCount = details.numberOfSeasons,
            )
        }
    }

    fun onSetRating(rating: Double?) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch { repository.setRating(details.toSummary(), rating) }
    }

    fun onSetReview(review: String?) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch { repository.setReview(details.toSummary(), review) }
    }

    fun onToggleEpisodeWatch(episode: EpisodeItem) {
        val details = _uiState.value.details ?: return
        val watched = _uiState.value.episodeStates[episode.seasonNumber]
            ?.get(episode.episodeNumber)?.isWatched ?: false
        val seasonTotal = _uiState.value.seasons[episode.seasonNumber]?.episodes?.size
        viewModelScope.launch {
            repository.setEpisodeWatched(
                showId = details.mediaId,
                mediaType = details.mediaType,
                seasonNumber = episode.seasonNumber,
                episodeNumber = episode.episodeNumber,
                episodeId = episode.episodeId,
                title = episode.name,
                watched = !watched,
                seasonTotal = seasonTotal,
            )
        }
    }

    fun onSetEpisodeRating(episode: EpisodeItem, rating: Double?) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            repository.setEpisodeRating(
                showId = details.mediaId,
                mediaType = details.mediaType,
                seasonNumber = episode.seasonNumber,
                episodeNumber = episode.episodeNumber,
                episodeId = episode.episodeId,
                title = episode.name,
                rating = rating,
            )
        }
    }

    private suspend fun observeDetails(mediaType: String, mediaId: Long, language: String) {
        repository.observeDetails(mediaType, mediaId, language).collect { details ->
            _uiState.update { state ->
                state.copy(
                    details = details,
                    loading = state.loading && details == null,
                )
            }
        }
    }

    private suspend fun observeUserState(mediaId: Long, mediaType: String) {
        repository.observeUserState(mediaId, mediaType).collect { userState ->
            _uiState.update { it.copy(userState = userState) }
        }
    }

    private suspend fun observeEpisodeStates(showId: Long) {
        repository.observeEpisodeStates(showId).collect { states ->
            _uiState.update { state ->
                state.copy(
                    episodeStates = states.groupBy(
                        keySelector = { it.seasonNumber },
                        valueTransform = { it.episodeNumber to it },
                    ).mapValues { (_, values) -> values.toMap() },
                )
            }
        }
    }

    private suspend fun refresh(force: Boolean) {
        _uiState.update { it.copy(refreshing = true) }
        val state = _uiState.value
        val details = repository.refreshDetails(state.mediaType, state.mediaId, force = force)
        // Adult protection: never render an adult-flagged title while the filter is on (§5.3).
        if (details != null && details.isAdult && contentFilter.hideAdult.value) {
            _uiState.update { it.copy(refreshing = false, loading = false, error = false, blocked = true) }
            return
        }
        _uiState.update {
            it.copy(
                refreshing = false,
                loading = false,
                error = details == null,
            )
        }
        if (details != null) {
            loadParentsGuide(details.externalIds?.imdbId)
        }
        if (details != null && details.isSeries) {
            val season = _uiState.value.selectedSeason
                ?: details.seasons.firstOrNull()?.seasonNumber
            if (season != null) {
                _uiState.update { it.copy(selectedSeason = season) }
                loadSeason(details.mediaId, season)
            }
            loadMatrixRatings(details)
        }
    }

    private suspend fun loadParentsGuide(imdbId: String?) {
        if (imdbId.isNullOrBlank()) return
        _uiState.update { it.copy(parentsGuideImdbId = imdbId) }
        val guide = runCatching { repository.parentsGuide(imdbId) }.getOrNull() ?: return
        _uiState.update { it.copy(parentsGuide = guide) }
    }

    private suspend fun loadSeason(mediaId: Long, seasonNumber: Int) {
        if (_uiState.value.seasons.containsKey(seasonNumber)) return
        _uiState.update { it.copy(seasonLoading = true) }
        runCatching { repository.season(mediaId, seasonNumber) }
            .onSuccess { season ->
                _uiState.update {
                    it.copy(seasons = it.seasons + (seasonNumber to season), seasonLoading = false)
                }
                _uiState.value.details?.externalIds?.imdbId?.let { imdbId ->
                    loadEpisodeRatings(imdbId, seasonNumber)
                }
            }
            .onFailure { _uiState.update { it.copy(seasonLoading = false) } }
    }

    /**
     * Matrix fill-in (MODIFICATIONS §4.4): the ratings grid shows every season, so each season's
     * IMDb ratings are fetched sequentially in the background (Room-cached, cheap on re-entry) and
     * merged into the state as they arrive.
     */
    private var matrixRatingsJob: Job? = null

    private fun loadMatrixRatings(details: MediaDetails) {
        val imdbId = details.externalIds?.imdbId ?: return
        if (matrixRatingsJob?.isActive == true) return
        matrixRatingsJob = viewModelScope.launch {
            details.seasons
                .filter { it.seasonNumber > 0 }
                .sortedBy { it.seasonNumber }
                .forEach { season ->
                    if (_uiState.value.episodeRatings[season.seasonNumber] == null) {
                        loadEpisodeRatings(imdbId, season.seasonNumber)
                    }
                }
        }
    }

    /** IMDb episode ratings for a season (falls back to TMDB when the shard has no entry). */
    private suspend fun loadEpisodeRatings(imdbId: String, seasonNumber: Int) {
        val ratingsMap = runCatching { ratings.episodeRatings(imdbId, seasonNumber) }
            .getOrDefault(emptyMap())
        _uiState.update {
            it.copy(episodeRatings = it.episodeRatings + (seasonNumber to ratingsMap))
        }
    }

    private suspend fun observeSubscription(mediaId: Long, mediaType: String) {
        notifications.observeSubscription(mediaId, mediaType).collect { subscription ->
            _uiState.update { it.copy(subscriptionSubscribed = subscription != null) }
        }
    }
}
