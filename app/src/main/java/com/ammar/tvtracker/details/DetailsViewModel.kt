package com.ammar.tvtracker.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.model.CastMember
import com.ammar.tvtracker.core.model.Genre
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.model.MediaType
import com.ammar.tvtracker.core.model.Season
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PosterPickerState(
    val posters: List<String> = emptyList(),
    val isLoading: Boolean = false,
)

data class DetailsUiState(
    val mediaType: MediaType = MediaType.MOVIE,
    val mediaId: Int = 0,
    val title: String = "",
    val overview: String = "",
    val posterUrl: String? = null,
    val originalPosterUrl: String? = null,
    val backdropUrl: String? = null,
    val isCustomPoster: Boolean = false,
    val releaseDate: String = "",
    val voteAverage: Double = 0.0,
    val genres: List<Genre> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val seasons: List<Season> = emptyList(),
    val similarItems: List<MediaItem> = emptyList(),
    val userRating: Float? = null,
    val isLiked: Boolean = false,
    val userReview: String? = null,
    val watchedDate: String? = null,
    val inWatchLater: Boolean = false,
    val status: String = "",
    val episodeRunTime: List<Int> = emptyList(),
    val numberOfEpisodes: Int = 0,
    val numberOfSeasons: Int = 0,
    val videos: List<DetailsRepository.VideoItem> = emptyList(),
    val networks: List<DetailsRepository.NetworkItem> = emptyList(),
    val providers: List<DetailsRepository.ProviderItem> = emptyList(),
    val imdbId: String? = null,
    val normalizedRating: Double? = null,
    val normalizedVotes: Int? = null,
    val homepage: String? = null,
    val galleryImages: List<String> = emptyList(),
    val allEpisodes: List<DetailsRepository.EpisodeItem> = emptyList(),
    val seasonAverages: Map<Int, String> = emptyMap(),
    val totalEpisodesRating: String = "-",
    val topEpisodes: List<DetailsRepository.EpisodeItem> = emptyList(),
    val worstEpisodes: List<DetailsRepository.EpisodeItem> = emptyList(),
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val errorMessage: String = "",
)

@HiltViewModel
class DetailsViewModel @Inject constructor(
    private val repository: DetailsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private val _posterPickerState = MutableStateFlow(PosterPickerState(isLoading = true))
    val posterPickerState: StateFlow<PosterPickerState> = _posterPickerState.asStateFlow()

    fun load(mediaType: MediaType, id: Int) {
        if (_uiState.value.mediaId == id && _uiState.value.mediaType == mediaType) return
        viewModelScope.launch {
            _uiState.value = DetailsUiState(mediaType = mediaType, mediaId = id, isLoading = true)
            try {
                val json = repository.details(mediaType, id)
                if (json == null) {
                    _uiState.value = _uiState.value.copy(isLoading = false, isError = true, errorMessage = "فشل تحميل التفاصيل")
                    return@launch
                }
                val title = repository.parseTitle(json)
                val tmdbPoster = repository.parsePosterPath(json)
                val mt = mediaType.name.lowercase()
                val custom = repository.customPoster(mt, id)
                val posterPath = custom ?: tmdbPoster
                val originalPosterUrl = tmdbPoster
                val ratingEntity = repository.rating(id, mt)
                val watchLater = repository.watchLater(id, mt)
                val similar = repository.similarItems(mediaType, id)
                val imdbId = repository.parseImdbId(json)
                val imdbRating = if (imdbId != null) repository.fetchImdbRating(imdbId) else null

                _uiState.value = _uiState.value.copy(
                    title = title,
                    overview = repository.parseOverview(json),
                    posterUrl = posterPath,
                    originalPosterUrl = originalPosterUrl,
                    isCustomPoster = custom != null,
                    backdropUrl = repository.parseBackdropPath(json),
                    releaseDate = repository.parseReleaseDate(json),
                    voteAverage = repository.parseVoteAverage(json),
                    genres = repository.parseGenres(json),
                    cast = repository.parseCast(json),
                    seasons = repository.parseSeasons(json),
                    similarItems = similar,
                    userRating = ratingEntity?.rating,
                    isLiked = ratingEntity?.isLiked ?: false,
                    userReview = ratingEntity?.review,
                    watchedDate = ratingEntity?.watchedDate,
                    inWatchLater = watchLater != null,
                    status = repository.parseStatus(json),
                    episodeRunTime = repository.parseEpisodeRunTime(json),
                    numberOfEpisodes = repository.parseNumberOfEpisodes(json),
                    numberOfSeasons = repository.parseNumberOfSeasons(json),
                    videos = repository.parseVideos(json),
                    networks = repository.parseNetworks(json),
                    providers = repository.parseWatchProviders(json),
                    imdbId = imdbId,
                    normalizedRating = imdbRating?.first,
                    normalizedVotes = imdbRating?.second,
                    homepage = repository.parseHomepage(json),
                    galleryImages = repository.parseBackdropImages(json),
                    isLoading = false,
                )
                TVTrackerLogger.d("Loaded details for $mediaType $id")

                // Episode grid loads asynchronously so UI isn't blocked
                if (mediaType == MediaType.TV) {
                    val numSeasons = repository.parseNumberOfSeasons(json)
                    if (numSeasons > 0) {
                        viewModelScope.launch {
                            val episodes = repository.allSeasonEpisodes(id, numSeasons)
                            val seasonAverages = repository.computeSeasonAverages(episodes)
                            val totalRating = repository.computeTotalEpisodesRating(episodes)
                            val top = repository.topEpisodes(episodes)
                            val worst = repository.worstEpisodes(episodes)
                            _uiState.value = _uiState.value.copy(
                                allEpisodes = episodes,
                                seasonAverages = seasonAverages,
                                totalEpisodesRating = totalRating,
                                topEpisodes = top,
                                worstEpisodes = worst,
                            )
                            TVTrackerLogger.d("Episode grid loaded for $mediaType $id ($numSeasons seasons, ${episodes.size} episodes)")
                        }
                    }
                }
            } catch (e: Exception) {
                TVTrackerLogger.e("Error loading details", e)
                _uiState.value = _uiState.value.copy(isLoading = false, isError = true, errorMessage = "حدث خطأ: ${e.message}")
            }
        }
    }

    fun saveRating(rating: Float, isLiked: Boolean = false, review: String? = null, watchedDate: String? = null) {
        val state = _uiState.value
        viewModelScope.launch {
            repository.saveRating(state.mediaId, state.mediaType.name.lowercase(), state.title, state.posterUrl, rating, isLiked, review, watchedDate)
            _uiState.value = state.copy(userRating = rating, isLiked = isLiked, userReview = review, watchedDate = watchedDate)
        }
    }

    fun deleteRating() {
        val state = _uiState.value
        viewModelScope.launch {
            repository.deleteRating(state.mediaId, state.mediaType.name.lowercase())
            _uiState.value = state.copy(userRating = null)
        }
    }

    fun toggleWatchLater() {
        val state = _uiState.value
        viewModelScope.launch {
            val added = repository.toggleWatchLater(state.mediaId, state.mediaType.name.lowercase(), state.title, state.posterUrl)
            _uiState.value = state.copy(inWatchLater = added)
        }
    }

    // ── Poster Picker ──
    fun loadAlternativePosters() {
        val state = _uiState.value
        _posterPickerState.value = PosterPickerState(isLoading = true)
        viewModelScope.launch {
            val candidates = repository.fetchPosterCandidates(state.mediaType, state.mediaId)
            val sorted = repository.sortPosters(candidates)
            _posterPickerState.value = PosterPickerState(posters = sorted, isLoading = false)
        }
    }

    fun setCustomPoster(posterUrl: String) {
        val state = _uiState.value
        viewModelScope.launch {
            repository.setCustomPoster(state.mediaType.name.lowercase(), state.mediaId, posterUrl)
            val custom = repository.customPoster(state.mediaType.name.lowercase(), state.mediaId)
            _uiState.value = state.copy(posterUrl = custom, isCustomPoster = true)
            _posterPickerState.value = PosterPickerState(isLoading = true)
        }
    }

    fun deleteCustomPoster() {
        val state = _uiState.value
        viewModelScope.launch {
            repository.deleteCustomPoster(state.mediaType.name.lowercase(), state.mediaId)
            _uiState.value = state.copy(posterUrl = state.originalPosterUrl, isCustomPoster = false)
            _posterPickerState.value = PosterPickerState(isLoading = true)
        }
    }

    fun dismissPosterPicker() {
        _posterPickerState.value = PosterPickerState(isLoading = true)
    }
}
