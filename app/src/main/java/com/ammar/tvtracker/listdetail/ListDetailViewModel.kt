package com.ammar.tvtracker.listdetail

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import com.ammar.tvtracker.core.database.entity.ItemKey
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.listdetail.ListDetailRepository.PickerItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.ammar.tvtracker.core.util.TVTrackerLogger

data class PersonalRatingData(
    val rating: Float,
    val isLiked: Boolean = false,
    val review: String? = null,
)

data class ListDetailUiState(
    val list: CustomListEntity? = null,
    val items: List<ListItemData> = emptyList(),
    val isLoading: Boolean = true,
    val personalRatings: Map<String, PersonalRatingData> = emptyMap(),
    val errorMessage: String? = null,
)

enum class PickerStep { Seasons, Episodes, Characters }

data class SearchUiState(
    val query: String = "",
    val results: List<SearchResultItem> = emptyList(),
    val isSearching: Boolean = false,
    val pickerTitle: String? = null,
    val pickerItems: List<PickerItem> = emptyList(),
    val isLoadingPicker: Boolean = false,
    val pickerStep: PickerStep? = null,
)

data class PosterPickerState(
    val item: ListItemData,
    val posters: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val showWorkPostersLink: Boolean = false,
    val workPostersLoaded: Boolean = false,
    val isCustomPoster: Boolean = false,
    val currentPosterUrl: String? = null,
)

data class SecondaryPosterPickerState(
    val item: ListItemData,
    val posters: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val hasCurrentSecondary: Boolean = false,
    val currentSecondaryUrl: String? = null,
)

data class RatingDialogState(
    val item: ListItemData,
    val currentRating: Float?,
    val isLiked: Boolean,
    val currentReview: String?,
    val watchedDate: String?,
)

@HiltViewModel
class ListDetailViewModel @Inject constructor(
    private val repository: ListDetailRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ListDetailUiState())
    val uiState: StateFlow<ListDetailUiState> = _uiState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _ratingState = MutableStateFlow<RatingDialogState?>(null)
    val ratingState: StateFlow<RatingDialogState?> = _ratingState.asStateFlow()

    private val _posterPickerState = MutableStateFlow<PosterPickerState?>(null)
    val posterPickerState: StateFlow<PosterPickerState?> = _posterPickerState.asStateFlow()

    private val _secondaryPosterPickerState = MutableStateFlow<SecondaryPosterPickerState?>(null)
    val secondaryPosterPickerState: StateFlow<SecondaryPosterPickerState?> = _secondaryPosterPickerState.asStateFlow()

    fun loadList(listId: String) {
        viewModelScope.launch {
            repository.getList(listId).collect { listEntity ->
                _uiState.update { it.copy(list = listEntity) }
                if (listEntity != null) {
                    loadItems(listEntity.id)
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    private suspend fun loadItems(listId: String) {
        _uiState.update { it.copy(isLoading = true) }
        val keys = repository.getItemsKeys(listId)
        val data = keys.mapNotNull { repository.fetchItemData(it) }
        val customPosters = repository.getCustomPosters(listId)
        val customSecondaryPosters = repository.getCustomSecondaryPosters(listId)
        val dataWithPosters = data.map { item ->
            var modified = item
            // 1) global media_posters table — fallback before list-level
            val globalPoster = repository.getGlobalCustomPoster(item.key)
            if (globalPoster != null) {
                modified = modified.copy(posterPath = globalPoster)
            }
            // 2) list-level custom poster (detailsJson customPosters) — overrides global
            customPosters[item.key.encode()]?.let { raw ->
                val full = if (raw.startsWith("http")) raw else "https://image.tmdb.org/t/p/w342$raw"
                modified = modified.copy(posterPath = full)
            }
            // 3) custom secondary posters
            customSecondaryPosters[item.key.encode()]?.let { raw2 ->
                val full2 = if (raw2.startsWith("http")) raw2 else "https://image.tmdb.org/t/p/w342$raw2"
                modified = modified.copy(secondaryPosterPath = full2)
            }
            modified
        }
        val ratings = repository.getRatingsForItems(listId, keys).mapValues { (_, r) -> PersonalRatingData(r.rating, r.isLiked, r.review) }
        _uiState.update { it.copy(items = dataWithPosters, personalRatings = ratings, isLoading = false) }
        try {
            // Log which items ended up with custom posters for easier debugging
            dataWithPosters.forEach { itItem ->
                if (!itItem.posterPath.isNullOrBlank()) {
                    TVTrackerLogger.d("loadItems: item=${itItem.key.encode()} poster=${itItem.posterPath}")
                }
            }
        } catch (_: Exception) {}
    }

    // ── Search ──
    fun search(query: String) {
        val list = _uiState.value.list ?: return
        val contentType = list.contentType
        _searchState.update { it.copy(query = query, isSearching = true) }
        viewModelScope.launch {
            val results = when {
                contentType.contains("character", ignoreCase = true) -> repository.searchMovies(query) + repository.searchShows(query)
                contentType.contains("movie", ignoreCase = true) || contentType.contains("movies", ignoreCase = true) -> repository.searchMovies(query)
                else -> repository.searchShows(query)
            }
            _searchState.update { it.copy(results = results, isSearching = false) }
        }
    }

    fun resetSearch() {
        _searchState.value = SearchUiState()
    }

    // ── Picker (seasons / episodes / characters) ──
    fun showSeasons(showId: Int, showName: String) {
        _searchState.update { it.copy(pickerTitle = "اختر موسماً من: $showName", pickerStep = PickerStep.Seasons, isLoadingPicker = true, pickerItems = emptyList()) }
        viewModelScope.launch {
            val items = repository.getSeasons(showId)
            _searchState.update { it.copy(pickerItems = items, isLoadingPicker = false) }
        }
    }

    fun showEpisodes(showId: Int, seasonNum: Int) {
        _searchState.update { it.copy(pickerTitle = "اختر حلقة", pickerStep = PickerStep.Episodes, isLoadingPicker = true, pickerItems = emptyList()) }
        viewModelScope.launch {
            val items = repository.getEpisodes(showId, seasonNum)
            _searchState.update { it.copy(pickerItems = items, isLoadingPicker = false) }
        }
    }

    fun showCharacters(mediaId: Int, isMovie: Boolean) {
        _searchState.update { it.copy(pickerTitle = "اختر شخصية", pickerStep = PickerStep.Characters, isLoadingPicker = true, pickerItems = emptyList()) }
        viewModelScope.launch {
            val items = repository.getCredits(mediaId, isMovie)
            _searchState.update { it.copy(pickerItems = items, isLoadingPicker = false) }
        }
    }

    fun closePicker() {
        _searchState.update { it.copy(pickerTitle = null, pickerStep = null, pickerItems = emptyList(), isLoadingPicker = false) }
    }

    // ── Add ──
    fun addItem(key: ItemKey) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            repository.addItem(listId, key)
            loadItems(listId)
        }
    }

    fun removeItem(index: Int) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            repository.removeItem(listId, index)
            loadItems(listId)
        }
    }

    fun moveItem(from: Int, to: Int) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            repository.moveItem(listId, from, to)
            loadItems(listId)
        }
    }

    private val _renameSuccess = MutableSharedFlow<Unit>()
    val renameSuccess: SharedFlow<Unit> = _renameSuccess.asSharedFlow()

    fun renameList(name: String) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            if (repository.countByNameExcluding(name, listId) > 0) {
                _uiState.update { it.copy(errorMessage = "الاسم موجود مسبقاً") }
                return@launch
            }
            repository.renameList(listId, name)
            val updatedList = _uiState.value.list?.copy(name = name)
            _uiState.update { it.copy(list = updatedList, errorMessage = null) }
            _renameSuccess.emit(Unit)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun updateDetails(detailsJson: String) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            repository.updateDetails(listId, detailsJson)
        }
    }

    // ── Rating Dialog ──
    fun openRating(item: ListItemData) {
        val listId = _uiState.value.list?.id ?: return
        viewModelScope.launch {
            try {
                val existing = repository.getRating(listId, item.key)
                _ratingState.value = RatingDialogState(
                    item = item,
                    currentRating = existing?.rating,
                    isLiked = existing?.isLiked ?: false,
                    currentReview = existing?.review,
                    watchedDate = existing?.watchedDate,
                )
            } catch (_: Exception) {
                _ratingState.value = RatingDialogState(
                    item = item,
                    currentRating = null,
                    isLiked = false,
                    currentReview = null,
                    watchedDate = null,
                )
            }
        }
    }

    fun saveRating(rating: Float, isLiked: Boolean, review: String?, watchedDate: String?) {
        val state = _ratingState.value ?: return
        val key = state.item.key
        val title = state.item.title
        val posterPath = state.item.posterPath
        _ratingState.value = null
        viewModelScope.launch {
            val listId = _uiState.value.list?.id ?: return@launch
            repository.saveRating(listId, key, title, posterPath, rating, isLiked, review, watchedDate)
            val keys = _uiState.value.items.map { it.key }
            val ratings = repository.getRatingsForItems(listId, keys).mapValues { (_, r) -> PersonalRatingData(r.rating, r.isLiked, r.review) }
            _uiState.update { it.copy(personalRatings = ratings) }
        }
    }

    fun deleteRating() {
        val state = _ratingState.value ?: return
        _ratingState.value = null
        viewModelScope.launch {
            val listId = _uiState.value.list?.id ?: return@launch
            repository.deleteRating(listId, state.item.key)
            val keys = _uiState.value.items.map { it.key }
            val ratings = repository.getRatingsForItems(listId, keys).mapValues { (_, r) -> PersonalRatingData(r.rating, r.isLiked, r.review) }
            _uiState.update { it.copy(personalRatings = ratings) }
        }
    }

    fun closeRating() {
        _ratingState.value = null
    }

    // ── Target aspect ratio matching web's getBestMatchingImage logic ──
    private fun calculateTargetRatio(isEpisode: Boolean, isSecondary: Boolean, hasSecondaryImg: Boolean, viewType: String): Double {
        val targetHeight = 1.0
        val targetWidth = when (viewType) {
            "list" -> {
                if (!isEpisode) {
                    if (isSecondary || hasSecondaryImg) 0.67 else 1.33
                } else {
                    if (isSecondary) 1.67 else if (hasSecondaryImg) 1.11 else 0.67
                }
            }
            else -> { // cards
                if (!isEpisode) {
                    if (isSecondary || hasSecondaryImg) 0.33 else 0.67
                } else {
                    if (isSecondary) 1.67 else if (hasSecondaryImg) 1.11 else 0.77
                }
            }
        }
        return targetHeight / targetWidth
    }

    // ── Poster Picker ──
    fun loadAlternativePosters(item: ListItemData) {
        val viewType = _uiState.value.list?.viewType ?: "cards"
        val isEpisode = item.mediaType == "episode"
        val hasSecondary = item.secondaryPosterPath != null
        val targetRatio = calculateTargetRatio(isEpisode, false, hasSecondary, viewType)
        val isCharacter = item.key.type == "character" || item.key.type == "person"
        val list = _uiState.value.list
        val isCustom = if (list != null) {
            val customPosters = repository.parseCustomPosters(list.detailsJson)
            customPosters.containsKey(item.key.encode())
        } else false
        val hasWork = isCharacter && item.key.seasonNum != null
        _posterPickerState.value = PosterPickerState(
            item = item, isLoading = true,
            showWorkPostersLink = false,
            isCustomPoster = isCustom,
            currentPosterUrl = item.posterUrl,
        )
        viewModelScope.launch {
            val posters = repository.fetchAlternativePosters(item.key, targetRatio)
            _posterPickerState.update { it?.copy(
                posters = posters,
                isLoading = false,
                showWorkPostersLink = hasWork,
            ) }
        }
    }

    fun loadWorkPosters() {
        val state = _posterPickerState.value ?: return
        _posterPickerState.update { it?.copy(isLoading = true) }
        viewModelScope.launch {
            val workPosters = repository.fetchWorkPosters(state.item.key)
            _posterPickerState.update { it?.copy(
                posters = (it?.posters ?: emptyList()) + workPosters,
                isLoading = false,
                workPostersLoaded = true,
            ) }
        }
    }

    fun setCustomPoster(posterUrl: String) {
        val state = _posterPickerState.value ?: return
        val listId = _uiState.value.list?.id ?: return
        val encodedKey = state.item.key.encode()
        val posterPath = posterUrl
            .replace("https://image.tmdb.org/t/p/w342", "")
            .replace("https://image.tmdb.org/t/p/w500", "")
        viewModelScope.launch {
            // Normalize TMDB urls to store relative paths like "/abc.jpg" so reading logic is consistent.
            val normalized = when {
                posterPath.startsWith("http") && posterPath.contains("image.tmdb.org/t/p/") -> {
                    // posterPath could be https://image.tmdb.org/t/p/w342/xxx.jpg or other size
                    val after = posterPath.substringAfter("image.tmdb.org/t/p/") // e.g. "w342/xxx.jpg"
                    val relative = after.substringAfter('/') // e.g. "xxx.jpg"
                    "/$relative"
                }
                else -> posterPath
            }
            TVTrackerLogger.d("setCustomPoster: list=$listId key=$encodedKey stored=$normalized")
            repository.setCustomPoster(listId, encodedKey, normalized)
            _posterPickerState.value = null
            loadItems(listId)
        }
    }

    fun uploadAndSetCustomPoster(uri: Uri) {
        val state = _posterPickerState.value ?: return
        val listId = _uiState.value.list?.id ?: return
        val encodedKey = state.item.key.encode()
        _posterPickerState.update { it?.copy(isLoading = true) }
        viewModelScope.launch {
            val url = repository.uploadImage(uri)
            if (url != null) {
                repository.setCustomPoster(listId, encodedKey, url)
                _posterPickerState.value = null
                loadItems(listId)
            } else {
                _posterPickerState.update { it?.copy(isLoading = false) }
            }
        }
    }

    fun removeCustomPoster() {
        val state = _posterPickerState.value ?: return
        val listId = _uiState.value.list?.id ?: return
        val encodedKey = state.item.key.encode()
        viewModelScope.launch {
            repository.removeCustomPoster(listId, encodedKey)
            _posterPickerState.value = null
            loadItems(listId)
        }
    }

    fun closePosterPicker() {
        _posterPickerState.value = null
    }

    // ── Secondary Poster Picker ──
    fun loadAlternativeSecondaryPosters(item: ListItemData) {
        val viewType = _uiState.value.list?.viewType ?: "cards"
        val isEpisode = item.mediaType == "episode"
        val hasSecondary = item.secondaryPosterPath != null
        val targetRatio = calculateTargetRatio(isEpisode, true, hasSecondary, viewType)
        val hasCurrent = item.secondaryPosterPath != null
        _secondaryPosterPickerState.value = SecondaryPosterPickerState(
            item = item, isLoading = true, hasCurrentSecondary = hasCurrent,
            currentSecondaryUrl = item.secondaryPosterUrl,
        )
        viewModelScope.launch {
            val posters = repository.fetchSecondaryPosters(item.key, targetRatio)
            _secondaryPosterPickerState.update { it?.copy(posters = posters, isLoading = false) }
        }
    }

    fun setCustomSecondaryPoster(posterUrl: String) {
        val state = _secondaryPosterPickerState.value ?: return
        val listId = _uiState.value.list?.id ?: return
        val encodedKey = state.item.key.encode()
        val posterPath = posterUrl
            .replace("https://image.tmdb.org/t/p/w342", "")
            .replace("https://image.tmdb.org/t/p/w500", "")
        viewModelScope.launch {
            repository.setCustomSecondaryPoster(listId, encodedKey, posterPath)
            _secondaryPosterPickerState.value = null
            loadItems(listId)
        }
    }

    fun removeCustomSecondaryPoster() {
        val state = _secondaryPosterPickerState.value ?: return
        val listId = _uiState.value.list?.id ?: return
        val encodedKey = state.item.key.encode()
        viewModelScope.launch {
            repository.removeCustomSecondaryPoster(listId, encodedKey)
            _secondaryPosterPickerState.value = null
            loadItems(listId)
        }
    }

    fun closeSecondaryPosterPicker() {
        _secondaryPosterPickerState.value = null
    }
}
