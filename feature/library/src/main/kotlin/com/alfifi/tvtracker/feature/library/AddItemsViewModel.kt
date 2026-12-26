package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the "add items" sheet: free search across movies/series/people plus a paste box for raw
 * keys and TMDB links (MODIFICATIONS §2.4).
 *
 * Seasons and episodes used to be reachable through a hidden per-item "expand" action that hijacked
 * this same sheet; they now have their own visible flow in [AddEpisodesViewModel], so this sheet
 * only ever answers one question: what do you want to add?
 */
@HiltViewModel
class AddItemsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val browse: BrowseRepository,
    private val enrichment: ListEnrichmentRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddItemsUiState())
    val uiState: StateFlow<AddItemsUiState> = _uiState.asStateFlow()

    private var existingKeys: Set<String> = emptySet()

    /** The in-flight search; a new keystroke cancels it so an older answer cannot land last. */
    private var searchJob: Job? = null
    private var existingKeysJob: Job? = null
    private var confirmJob: Job? = null
    private var pasteJob: Job? = null

    /** Called when the sheet opens for a list. */
    fun bind(listId: Long) {
        // The previous open's search must not land on this fresh state (its results and
        // loading=false would paint over the new sheet) — the sibling pickers cancel here too.
        searchJob?.cancel()
        searchJob = null
        confirmJob?.cancel()
        confirmJob = null
        pasteJob?.cancel()
        pasteJob = null
        existingKeysJob?.cancel()
        _uiState.value = AddItemsUiState(listId = listId)
        existingKeysJob = viewModelScope.launch {
            existingKeys = runCatchingCancellable { library.existingItemKeys(listId) }.getOrDefault(emptySet())
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, error = false) }
        searchJob?.cancel()
        if (query.trim().length < MIN_QUERY) {
            _uiState.update { it.copy(options = emptyList(), selected = emptySet()) }
            return
        }
        // Debounced: every keystroke used to fire its own request, and the slower answer could
        // overwrite the newer one — the list flickered between two queries while the user typed.
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            search(query.trim())
        }
    }

    /** Debounced search cannot resend an unchanged query, so retry launches the same one at once. */
    fun onRetrySearch() {
        val query = _uiState.value.query.trim()
        if (query.length < MIN_QUERY) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { search(query) }
    }

    fun onPasteChange(value: String) = _uiState.update { it.copy(paste = value, error = false) }

    /** Parses the pasted text (item key or TMDB link) and adds it with its real name and poster. */
    fun onPasteSubmit() {
        // Single-flight, same pattern as onConfirm: a second rapid paste must not issue a
        // second write (storage dedupes the row, but the stale completion would clear the
        // paste box the user may already be typing the next key into).
        if (pasteJob?.isActive == true) return
        val ref = parsePastedRef(_uiState.value.paste)
        if (ref == null) {
            _uiState.update { it.copy(error = true) }
            return
        }
        pasteJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            try {
                // The key alone is not a title: resolve it through the same resolver the importer uses,
                // so a pasted «tv:1396:s2» shows «الموسم 2» instead of the raw key.
                val snapshot = runCatchingCancellable { enrichment.resolve(ref) }.getOrNull()
                library.addToList(
                    listId = _uiState.value.listId,
                    ref = ref,
                    snapshot = snapshot ?: ListItemSnapshot(
                        title = ref.itemKey,
                        imageKind = ListImageKind.POSTER,
                    ),
                )
                existingKeys = existingKeys + ref.itemKey
                _uiState.update { it.copy(paste = "", error = false, loading = false) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update { it.copy(error = true) }
            } finally {
                _uiState.update { it.copy(loading = false) }
            }
        }
    }

    fun onToggle(key: String) = _uiState.update { state ->
        val selected = if (key in state.selected) state.selected - key else state.selected + key
        state.copy(selected = selected)
    }

    fun onSelectAll() = _uiState.update { state ->
        val selectable = state.options.filterNot { it.alreadyAdded }.map { it.ref.itemKey }.toSet()
        state.copy(selected = if (state.allSelected) emptySet() else selectable)
    }

    fun onConfirm() {
        // Single-flight: the repository dedupes by item key in a transaction, so a second tap
        // could never create duplicate rows — but it must not issue a second repository call,
        // nor let a stale second completion reset the state this confirm just produced.
        if (confirmJob?.isActive == true) return
        val state = _uiState.value
        val chosen = state.options.filter { it.ref.itemKey in state.selected }
        if (chosen.isEmpty()) return
        confirmJob = viewModelScope.launch {
            try {
                library.addItems(
                    listId = state.listId,
                    items = chosen.map { it.ref to it.snapshot },
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update { it.copy(error = true, loading = false) }
                return@launch
            }
            existingKeys = existingKeys + chosen.map { it.ref.itemKey }
            _uiState.value = AddItemsUiState(listId = state.listId)
        }
    }

    private suspend fun search(query: String) {
        _uiState.update { it.copy(loading = true) }
        val outcome = runCatchingCancellable { browse.searchAll(query) }
        val results = outcome.getOrDefault(emptyList())
        val options = results.mapNotNull { result ->
            when (result) {
                is SearchResult.Media -> result.summary.toOption()
                is SearchResult.Person -> AddItemOption(
                    ref = ListItemRef.Person(result.summary.id),
                    snapshot = ListItemSnapshot(
                        title = result.summary.name,
                        imagePath = result.summary.profilePath,
                        imageKind = ListImageKind.PROFILE,
                    ),
                    alreadyAdded = "person:${result.summary.id}" in existingKeys,
                )
            }
        }
        // Picks the user already made stay picked while their rows are still on screen; only the
        // ones the new answer no longer contains are dropped.
        val visible = options.filterNot { it.alreadyAdded }.map { it.ref.itemKey }.toSet()
        _uiState.update { state ->
            state.copy(
                loading = false,
                options = options,
                // A failed request used to land as an empty list, i.e. «لا نتائج» for a search that
                // never ran: the user retyped the same title and got the same silent answer.
                searchFailed = outcome.isFailure,
                selected = state.selected.filter { key -> key in visible }.toSet(),
            )
        }
    }

    private fun MediaSummary.toOption(): AddItemOption {
        val ref = if (mediaType == "tv") ListItemRef.Series(mediaId) else ListItemRef.Movie(mediaId)
        return AddItemOption(
            ref = ref,
            // The row is written complete: name, year, poster and the IMDb score the search
            // already knows. A shallow snapshot left the new row as a bare name until the
            // enrichment pass happened to run, which is what «بلا صورة/سنة/تقييم» looked like.
            snapshot = ListItemSnapshot(
                title = title,
                subtitle = releaseDate?.take(4),
                imagePath = posterPath,
                imageKind = ListImageKind.POSTER,
                meta = ListMeta(
                    rating = imdbRating,
                    stillPath = backdropPath,
                    genreIds = genreIds,
                    originCountries = originCountries,
                    originalLanguage = originalLanguage,
                ),
            ),
            alreadyAdded = ref.itemKey in existingKeys,
        )
    }

    private companion object {
        const val MIN_QUERY = 2
        const val SEARCH_DEBOUNCE_MS = 320L
    }
}

/** Accepts a raw item key (`tv:1396:s2`) or a TMDB link. */
internal fun parsePastedRef(raw: String): ListItemRef? {
    val text = raw.trim()
    return text
        .takeIf { it.isNotEmpty() }
        ?.let { parseListItemKey(it) ?: parseTmdbLink(it) }
}

private val TMDB_LINK =
    Regex("themoviedb\\.org/(movie|tv|person)/(\\d+)(?:/season/(\\d+))?(?:/episode/(\\d+))?")

/** Parses a `themoviedb.org/<kind>/<id>[/season/x][/episode/y]` URL. */
private fun parseTmdbLink(text: String): ListItemRef? {
    val tmdb = TMDB_LINK.find(text)
    val id = tmdb?.groupValues?.get(2)?.toLongOrNull()
    return if (tmdb == null || id == null) {
        null
    } else {
        tmdbRef(
            kind = tmdb.groupValues[1],
            id = id,
            season = tmdb.groupValues[3].toIntOrNull(),
            episode = tmdb.groupValues[4].toIntOrNull(),
        )
    }
}

private fun tmdbRef(kind: String, id: Long, season: Int?, episode: Int?): ListItemRef? = when (kind) {
    "movie" -> ListItemRef.Movie(id)
    "person" -> ListItemRef.Person(id)
    "tv" -> when {
        episode != null && season != null -> ListItemRef.Episode(id, season, episode)
        season != null -> ListItemRef.Season(id, season)
        else -> ListItemRef.Series(id)
    }
    else -> null
}
