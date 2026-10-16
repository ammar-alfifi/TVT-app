package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the unified "add items" sheet: free search across movies/series/people, a paste box for
 * keys/links, and the explicit "expand" flow (seasons / episodes / cast / person works) that inserts
 * after the source item without duplicates (MODIFICATIONS §2.4).
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one entry point per sheet interaction.
class AddItemsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val browse: BrowseRepository,
    private val details: DetailsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddItemsUiState())
    val uiState: StateFlow<AddItemsUiState> = _uiState.asStateFlow()

    private var existingKeys: Set<String> = emptySet()

    /** Called when the sheet opens for a list. */
    fun bind(listId: Long) {
        _uiState.value = AddItemsUiState(listId = listId)
        viewModelScope.launch {
            existingKeys = runCatching { library.existingItemKeys(listId) }.getOrDefault(emptySet())
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, mode = AddItemsMode.SEARCH, error = false) }
        if (query.trim().length < MIN_QUERY) {
            _uiState.update { it.copy(options = emptyList(), selected = emptySet()) }
            return
        }
        viewModelScope.launch { search(query.trim()) }
    }

    fun onPasteChange(value: String) = _uiState.update { it.copy(paste = value, error = false) }

    /** Parses the pasted text (item key or TMDB link) and adds it straight away. */
    fun onPasteSubmit() {
        val ref = parsePastedRef(_uiState.value.paste)
        if (ref == null) {
            _uiState.update { it.copy(error = true) }
            return
        }
        viewModelScope.launch {
            library.addToList(
                listId = _uiState.value.listId,
                ref = ref,
                snapshot = ListItemSnapshot(title = ref.itemKey, imageKind = ListImageKind.POSTER),
            )
            existingKeys = existingKeys + ref.itemKey
            _uiState.update { it.copy(paste = "", error = false) }
        }
    }

    fun onExpand(item: ListItem) {
        _uiState.update {
            it.copy(
                mode = AddItemsMode.EXPAND,
                loading = true,
                options = emptyList(),
                selected = emptySet(),
                expandTitle = item.title,
                afterKey = item.itemKey,
                query = "",
            )
        }
        viewModelScope.launch { loadExpansion(item) }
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
        val state = _uiState.value
        val chosen = state.options.filter { it.ref.itemKey in state.selected }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            library.addItems(
                listId = state.listId,
                items = chosen.map { it.ref to it.snapshot },
                afterKey = state.afterKey,
            )
            existingKeys = existingKeys + chosen.map { it.ref.itemKey }
            _uiState.value = AddItemsUiState(listId = state.listId)
        }
    }

    private suspend fun search(query: String) {
        _uiState.update { it.copy(loading = true) }
        val results = runCatching { browse.search(query) }.getOrDefault(emptyList())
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
        _uiState.update { it.copy(loading = false, options = options, selected = emptySet()) }
    }

    private suspend fun loadExpansion(item: ListItem) {
        val ref = parseListItemKey(item.itemKey)
        val options = when (ref) {
            is ListItemRef.Series -> seriesOptions(ref)
            is ListItemRef.Movie -> movieOptions(ref)
            is ListItemRef.Season -> seasonOptions(ref, item.workTitle ?: item.title)
            is ListItemRef.Person -> personOptions(ref)
            else -> emptyList()
        }.map { it.copy(alreadyAdded = it.ref.itemKey in existingKeys) }
        _uiState.update { it.copy(loading = false, options = options) }
    }

    private suspend fun seriesOptions(ref: ListItemRef.Series): List<AddItemOption> {
        val details = runCatching { details.refreshDetails("tv", ref.mediaId) }.getOrNull()
            ?: return emptyList()
        val seasons = details.seasons.map { season ->
            AddItemOption(
                ref = ListItemRef.Season(ref.mediaId, season.seasonNumber),
                snapshot = ListItemSnapshot(
                    title = season.name?.takeIf { it.isNotBlank() }
                        ?: "الموسم ${season.seasonNumber}",
                    subtitle = season.episodeCount.toString(),
                    workTitle = details.title,
                    imagePath = season.posterPath ?: details.posterPath,
                    imageKind = ListImageKind.POSTER,
                ),
            )
        }
        val cast = details.cast.map { member ->
            AddItemOption(
                ref = ListItemRef.Person(member.personId),
                snapshot = ListItemSnapshot(
                    title = member.name,
                    subtitle = member.character,
                    imagePath = member.profilePath,
                    imageKind = ListImageKind.PROFILE,
                ),
            )
        }
        return seasons + cast
    }

    private suspend fun movieOptions(ref: ListItemRef.Movie): List<AddItemOption> {
        val details = runCatching { details.refreshDetails("movie", ref.mediaId) }.getOrNull()
            ?: return emptyList()
        return details.cast.map { member ->
            AddItemOption(
                ref = ListItemRef.Person(member.personId),
                snapshot = ListItemSnapshot(
                    title = member.name,
                    subtitle = member.character,
                    imagePath = member.profilePath,
                    imageKind = ListImageKind.PROFILE,
                ),
            )
        }
    }

    private suspend fun seasonOptions(
        ref: ListItemRef.Season,
        workTitle: String,
    ): List<AddItemOption> {
        val season = runCatching { details.season(ref.showId, ref.seasonNumber) }.getOrNull()
            ?: return emptyList()
        return season.episodes.map { episode ->
            AddItemOption(
                ref = ListItemRef.Episode(ref.showId, episode.seasonNumber, episode.episodeNumber),
                snapshot = ListItemSnapshot(
                    title = episode.name?.takeIf { it.isNotBlank() }
                        ?: "حلقة ${episode.episodeNumber}",
                    subtitle = episode.airDate,
                    workTitle = workTitle,
                    imagePath = episode.stillPath,
                    imageKind = ListImageKind.STILL,
                ),
            )
        }
    }

    private suspend fun personOptions(ref: ListItemRef.Person): List<AddItemOption> {
        val person = runCatching { browse.personDetail(ref.personId) }.getOrNull()
            ?: return emptyList()
        return person.credits.map { credit -> credit.toOption() }
    }

    private fun MediaSummary.toOption(): AddItemOption {
        val ref = if (mediaType == "tv") ListItemRef.Series(mediaId) else ListItemRef.Movie(mediaId)
        return AddItemOption(
            ref = ref,
            snapshot = ListItemSnapshot(
                title = title,
                subtitle = releaseDate?.take(4),
                imagePath = posterPath,
                imageKind = ListImageKind.POSTER,
            ),
            alreadyAdded = ref.itemKey in existingKeys,
        )
    }

    private companion object {
        const val MIN_QUERY = 2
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
