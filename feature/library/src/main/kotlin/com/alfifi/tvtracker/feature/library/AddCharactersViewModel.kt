package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
 * Backs the «شخصيات» section of the add sheet.
 *
 * A character is not searchable on its own — TMDB multi-search returns people, not roles — so the
 * flow starts from the work: pick a movie or series (search it, or use one already in this list),
 * see its cast, and multi-select the roles to add. Each row carries the role's TVmaze portrait, and
 * the key written to the list is the web's `character:<personId>:<workId>[:movie]`, so the item
 * survives an export or a Telegram sync.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one handler per picker interaction keeps the sheet's callbacks flat.
class AddCharactersViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val browse: BrowseRepository,
    private val characterCast: CharacterCastRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddCharactersUiState())
    val uiState: StateFlow<AddCharactersUiState> = _uiState.asStateFlow()

    private var existingKeys: Set<String> = emptySet()
    private var boundListId: Long? = null
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private var existingKeysJob: Job? = null
    private var confirmJob: Job? = null

    /** Called every time the sheet opens for [listId]; resets the step but reuses the subscription. */
    fun bind(listId: Long) {
        searchJob?.cancel()
        loadJob?.cancel()
        confirmJob?.cancel()
        confirmJob = null
        // Tracked like the search/load jobs above: a second bind must cancel the first
        // load, or a slow existing-keys answer for the previous list lands in this sheet.
        existingKeysJob?.cancel()
        _uiState.value = AddCharactersUiState(listId = listId)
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
                    _uiState.update {
                        it.copy(
                            error = false,
                            inListWorks = items.mapNotNull { item -> item.toWorkOption() }
                                .distinctBy { work -> work.mediaId to work.isMovie },
                        )
                    }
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
        val works = outcome.getOrDefault(emptyList())
            .filterIsInstance<SearchResult.Media>()
            .filter { it.summary.mediaType == "movie" || it.summary.mediaType == "tv" }
            .map { it.summary.toWorkOption() }
        _uiState.update { it.copy(searching = false, results = works, searchFailed = outcome.isFailure) }
    }

    /** Opens a work and loads its cast. */
    fun onPickWork(work: CharacterWorkOption) {
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                step = CharacterPickerStep.CAST,
                work = work,
                characters = emptyList(),
                selected = emptySet(),
                loading = true,
                error = false,
                message = null,
            )
        }
        loadJob = viewModelScope.launch { loadCharacters(work) }
    }

    fun onToggle(personId: Long) = _uiState.update { state ->
        val character = state.characters.firstOrNull { it.personId == personId }
        if (character == null || character.added) {
            state
        } else {
            val selected = if (personId in state.selected) {
                state.selected - personId
            } else {
                state.selected + personId
            }
            state.copy(selected = selected, message = null)
        }
    }

    fun onSelectAll() = _uiState.update { state ->
        state.copy(
            selected = if (state.allSelected) emptySet() else state.selectable.map { it.personId }.toSet(),
        )
    }

    /** Adds the selected roles in one batch and keeps the sheet on the same cast. */
    fun onConfirm() {
        // Single-flight: the repository dedupes by item key in a transaction, so a second tap
        // could never create duplicate rows — but it must not issue a second repository call,
        // nor let a stale second completion overwrite the selection a subsequent tap made.
        val state = _uiState.value
        val work = state.work
        val chosen = state.characters.filter { it.personId in state.selected && !it.added }
        if (confirmJob?.isActive == true || work == null || chosen.isEmpty()) return
        confirmJob = viewModelScope.launch {
            val items = chosen.map { character ->
                ListItemRef.Character(
                    personId = character.personId,
                    workId = work.mediaId,
                    isMovie = work.isMovie,
                ) to ListItemSnapshot(
                    title = character.characterName,
                    subtitle = character.actorName,
                    workTitle = work.title,
                    imagePath = character.imagePath,
                    imageKind = ListImageKind.PROFILE,
                )
            }
            val added = runCatchingCancellable { library.addItems(state.listId, items) }.isSuccess
            if (added) {
                existingKeys = existingKeys + items.map { it.first.itemKey }
                _uiState.update { current ->
                    current.copy(
                        selected = emptySet(),
                        characters = current.characters.map { character ->
                            if (character.personId in state.selected) character.copy(added = true) else character
                        },
                        message = CharacterMessage.Added(chosen.size),
                    )
                }
            } else {
                _uiState.update { it.copy(message = CharacterMessage.Failed) }
            }
        }
    }

    /** Steps back to the works list; the sheet itself is dismissed by the caller. */
    fun onBack() {
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                step = CharacterPickerStep.WORKS,
                work = null,
                characters = emptyList(),
                selected = emptySet(),
                loading = false,
                error = false,
                message = null,
            )
        }
    }

    fun onRetry() {
        _uiState.value.work?.let(::onPickWork)
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null) }

    private suspend fun loadCharacters(work: CharacterWorkOption) {
        val members = try {
            characterCast.cast(work.mediaId, work.isMovie)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        if (members == null) {
            _uiState.update { it.copy(loading = false, error = true) }
            return
        }
        val characters = members.map { member ->
            CharacterOption(
                personId = member.personId,
                characterName = member.characterName,
                actorName = member.actorName,
                imagePath = member.imagePath,
                added = ListItemRef.Character(
                    personId = member.personId,
                    workId = work.mediaId,
                    isMovie = work.isMovie,
                ).itemKey in existingKeys,
            )
        }
        _uiState.update { it.copy(loading = false, error = false, characters = characters) }
    }

    private fun ListItem.toWorkOption(): CharacterWorkOption? = when (itemType) {
        ListItemType.MOVIE -> (parseListItemKey(itemKey) as? ListItemRef.Movie)?.let {
            CharacterWorkOption(
                mediaId = it.mediaId,
                title = title,
                year = subtitle,
                posterPath = imagePath,
                isMovie = true,
            )
        }

        ListItemType.TV -> (parseListItemKey(itemKey) as? ListItemRef.Series)?.let {
            CharacterWorkOption(
                mediaId = it.mediaId,
                title = title,
                year = subtitle,
                posterPath = imagePath,
            )
        }

        else -> null
    }

    private fun MediaSummary.toWorkOption() = CharacterWorkOption(
        mediaId = mediaId,
        title = title,
        year = releaseDate?.take(4),
        posterPath = posterPath,
        isMovie = mediaType == "movie",
    )

    private companion object {
        const val MIN_QUERY = 2
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
