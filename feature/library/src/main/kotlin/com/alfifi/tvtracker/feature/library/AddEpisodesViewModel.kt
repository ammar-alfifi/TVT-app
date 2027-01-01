package com.alfifi.tvtracker.feature.library

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the "الحلقات والمواسم" section of the add sheet.
 *
 * Replaces the removed per-item «توسيع» action: instead of hijacking a menu item on a card, the
 * user picks a series (search or one already in the list), sees its seasons with episode counts, and
 * can either add a whole season in one tap or open it and multi-select single episodes. Every step
 * has an explicit back target, a loading state and a retryable error, and already-added items are
 * shown as such instead of disappearing.
 */
@HiltViewModel
class AddEpisodesViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val browse: BrowseRepository,
    private val details: DetailsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddEpisodesUiState())
    val uiState: StateFlow<AddEpisodesUiState> = _uiState.asStateFlow()

    private var existingKeys: Set<String> = emptySet()
    private var boundListId: Long? = null
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private var confirmJob: Job? = null
    private var addSeasonJob: Job? = null
    private var existingKeysJob: Job? = null

    /**
     * Called every time the sheet opens for [listId]. The state is reset so a reopened sheet starts
     * on the first step instead of resuming a stale season, while the list subscription is reused.
     */
    fun bind(listId: Long) {
        searchJob?.cancel()
        loadJob?.cancel()
        confirmJob?.cancel()
        confirmJob = null
        addSeasonJob?.cancel()
        addSeasonJob = null
        // Tracked like the search/load jobs above: a second bind must cancel the first
        // load, or a slow existing-keys answer for the previous list lands in this sheet.
        // (onCleared needs no explicit cancel: viewModelScope is cancelled with the VM.)
        existingKeysJob?.cancel()
        _uiState.value = AddEpisodesUiState(listId = listId)
        existingKeysJob = viewModelScope.launch {
            existingKeys = runCatchingCancellable { library.existingItemKeys(listId) }.getOrDefault(emptySet())
        }
        if (boundListId == listId && listJob?.isActive == true) return
        boundListId = listId
        listJob?.cancel()
        listJob = viewModelScope.launch {
            library.observeListItems(listId)
                .catch { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    // A failed stream is an error state, not «the list is empty».
                    _uiState.update { it.copy(error = true) }
                }
                .collect { items ->
                    val shows = items.mapNotNull { it.toShowOption() }
                    _uiState.update { it.copy(error = false, inListShows = shows) }
                }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, message = null) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < MIN_QUERY) {
            _uiState.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            submitSearch(trimmed)
        }
    }

    /**
     * Re-runs the current query at once: the debounce in [onQueryChange] would never resend an
     * unchanged query, so a failed search needs an explicit retry.
     */
    fun onRetrySearch() {
        val trimmed = _uiState.value.query.trim()
        if (trimmed.length < MIN_QUERY) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { submitSearch(trimmed) }
    }

    private suspend fun submitSearch(trimmed: String) {
        _uiState.update { it.copy(searching = true, searchFailed = false) }
        val outcome = runCatchingCancellable { browse.search(trimmed) }
        val shows = outcome.getOrDefault(emptyList())
            .filterIsInstance<SearchResult.Media>()
            .filter { it.summary.mediaType == "tv" }
            .map { it.summary.toShowOption() }
        _uiState.update { it.copy(searching = false, results = shows, searchFailed = outcome.isFailure) }
    }

    /** Opens a series and loads its seasons. */
    fun onPickShow(show: EpisodeShowOption) {
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                step = EpisodePickerStep.SEASONS,
                show = show,
                seasons = emptyList(),
                season = null,
                episodes = emptyList(),
                selected = emptySet(),
                loading = true,
                error = false,
                message = null,
            )
        }
        loadJob = viewModelScope.launch { loadSeasons(show) }
    }

    /** Opens one season and lists its episodes. */
    fun onPickSeason(season: EpisodeSeasonOption) {
        val show = _uiState.value.show ?: return
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                step = EpisodePickerStep.EPISODES,
                season = season,
                episodes = emptyList(),
                selected = emptySet(),
                loading = true,
                error = false,
                message = null,
            )
        }
        loadJob = viewModelScope.launch { loadEpisodes(show, season) }
    }

    /** One tap adds the whole season as a single list item. */
    fun onAddSeason(number: Int) {
        // Single-flight: the repository dedupes by item key in a transaction, so a second tap
        // could never create a duplicate row — but it must not issue a second repository call,
        // nor let a stale completion overwrite the state the first add just produced.
        if (addSeasonJob?.isActive == true) return
        val state = _uiState.value
        val show = state.show
        val season = state.seasons.firstOrNull { it.number == number }
        if (show == null || season == null || season.added) return
        addSeasonJob = viewModelScope.launch {
            val ref = ListItemRef.Season(show.mediaId, number)
            val snapshot = ListItemSnapshot(
                title = season.title,
                subtitle = context.resources.getQuantityString(
                    R.plurals.library_episodes_count,
                    season.episodeCount,
                    season.episodeCount,
                ),
                workTitle = show.title,
                imagePath = season.posterPath,
                imageKind = ListImageKind.POSTER,
            )
            val added = runCatchingCancellable { library.addToList(state.listId, ref, snapshot) }.isSuccess
            if (added) {
                existingKeys = existingKeys + ref.itemKey
                _uiState.update { current ->
                    current.copy(
                        seasons = current.seasons.map { option ->
                            if (option.number == number) option.copy(added = true) else option
                        },
                        message = context.getString(R.string.library_episodes_season_added, season.title),
                        messageFailed = false,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        message = context.getString(R.string.library_episodes_add_failed),
                        messageFailed = true,
                    )
                }
            }
        }
    }

    fun onToggleEpisode(number: Int) = _uiState.update { state ->
        val episode = state.episodes.firstOrNull { it.number == number }
        if (episode == null || episode.added) {
            state
        } else {
            val selected = if (number in state.selected) state.selected - number else state.selected + number
            state.copy(selected = selected, message = null)
        }
    }

    fun onSelectAll() = _uiState.update { state ->
        state.copy(
            selected = if (state.allSelected) emptySet() else state.selectable.map { it.number }.toSet(),
        )
    }

    /** Adds the selected episodes in one batch and keeps the sheet open on the same season. */
    fun onConfirm() {
        // Single-flight (see onAddSeason): a second rapid confirm must not issue a second
        // repository call, and a stale second completion must not overwrite post-confirm state
        // (it maps episodes from the selection captured by its own call).
        if (confirmJob?.isActive == true) return
        val state = _uiState.value
        val show = state.show
        val season = state.season
        val chosen = state.episodes.filter { it.number in state.selected && !it.added }
        if (show == null || season == null || chosen.isEmpty()) return
        confirmJob = viewModelScope.launch {
            val items = chosen.map { episode ->
                ListItemRef.Episode(show.mediaId, season.number, episode.number) to ListItemSnapshot(
                    title = episode.title,
                    subtitle = episode.airDate,
                    workTitle = show.title,
                    imagePath = episode.stillPath,
                    imageKind = ListImageKind.STILL,
                )
            }
            val added = runCatchingCancellable { library.addItems(state.listId, items) }.isSuccess
            if (added) {
                existingKeys = existingKeys + items.map { it.first.itemKey }
                _uiState.update { current ->
                    current.copy(
                        selected = emptySet(),
                        episodes = current.episodes.map { episode ->
                            if (episode.number in state.selected) episode.copy(added = true) else episode
                        },
                        message = context.resources.getQuantityString(
                            R.plurals.library_episodes_added,
                            chosen.size,
                            chosen.size,
                        ),
                        messageFailed = false,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        message = context.getString(R.string.library_episodes_add_failed),
                        messageFailed = true,
                    )
                }
            }
        }
    }

    /** Steps back one level; the caller dismisses the sheet when already on the first step. */
    fun onBack() {
        loadJob?.cancel()
        when (_uiState.value.step) {
            EpisodePickerStep.EPISODES -> _uiState.update {
                it.copy(
                    step = EpisodePickerStep.SEASONS,
                    season = null,
                    episodes = emptyList(),
                    selected = emptySet(),
                    loading = false,
                    error = false,
                    message = null,
                )
            }

            EpisodePickerStep.SEASONS -> _uiState.update {
                it.copy(
                    step = EpisodePickerStep.SHOWS,
                    show = null,
                    seasons = emptyList(),
                    loading = false,
                    error = false,
                    message = null,
                )
            }

            EpisodePickerStep.SHOWS -> Unit
        }
    }

    fun onRetry() {
        val state = _uiState.value
        when (state.step) {
            EpisodePickerStep.SEASONS -> state.show?.let(::onPickShow)
            EpisodePickerStep.EPISODES -> state.season?.let(::onPickSeason)
            EpisodePickerStep.SHOWS -> Unit
        }
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null) }

    private suspend fun loadSeasons(show: EpisodeShowOption) {
        val aggregate = runCatchingCancellable { details.refreshDetails("tv", show.mediaId) }.getOrNull()
        if (aggregate == null) {
            _uiState.update { it.copy(loading = false, error = true) }
            return
        }
        val seasons = aggregate.seasons
            .sortedBy { it.seasonNumber }
            .map { season ->
                EpisodeSeasonOption(
                    number = season.seasonNumber,
                    title = (
                        season.name?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.library_season_default, season.seasonNumber)
                        ).withWesternDigits(),
                    // The same display count the details screen uses: a sealed season answers
                    // from its spine, while an unsealed season (special season 0 included)
                    // falls back to TMDB's dense count instead of claiming zero episodes.
                    episodeCount = season.effectiveNumbers.size,
                    posterPath = season.posterPath ?: show.posterPath,
                    added = seasonKey(show.mediaId, season.seasonNumber) in existingKeys,
                )
            }
        _uiState.update { it.copy(loading = false, error = false, seasons = seasons) }
    }

    private suspend fun loadEpisodes(show: EpisodeShowOption, season: EpisodeSeasonOption) {
        val detailsSeason = runCatchingCancellable { details.season(show.mediaId, season.number) }.getOrNull()
        if (detailsSeason == null) {
            _uiState.update { it.copy(loading = false, error = true) }
            return
        }
        // The spine decides which numbers exist; the listing only fills their metadata. An
        // orphan row (a mark outside the spine) is not offered for adding: it is not an episode
        // the app counts, and a list key for it would be a second numbering.
        val byNumber = detailsSeason.episodes.associateBy { it.episodeNumber }
        val episodes = detailsSeason.numbers.map { number ->
            val episode = byNumber[number]
            EpisodeOption(
                number = number,
                title = (
                    episode?.name?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.library_episode_default, number)
                    ).withWesternDigits(),
                airDate = episode?.airDate,
                stillPath = episode?.stillPath,
                added = episodeKey(show.mediaId, season.number, number) in existingKeys,
            )
        }
        _uiState.update { it.copy(loading = false, error = false, episodes = episodes) }
    }

    private fun ListItem.toShowOption(): EpisodeShowOption? =
        if (itemType != ListItemType.TV) {
            null
        } else {
            (parseListItemKey(itemKey) as? ListItemRef.Series)?.let { ref ->
                EpisodeShowOption(
                    mediaId = ref.mediaId,
                    title = title,
                    year = subtitle,
                    posterPath = imagePath,
                    inList = true,
                )
            }
        }

    private fun MediaSummary.toShowOption() = EpisodeShowOption(
        mediaId = mediaId,
        title = title,
        year = releaseDate?.take(4),
        posterPath = posterPath,
    )

    private companion object {
        const val MIN_QUERY = 2
        const val SEARCH_DEBOUNCE_MS = 300L

        fun seasonKey(showId: Long, season: Int) =
            ListItemRef.Season(showId, season).itemKey

        fun episodeKey(showId: Long, season: Int, episode: Int) =
            ListItemRef.Episode(showId, season, episode).itemKey
    }
}
