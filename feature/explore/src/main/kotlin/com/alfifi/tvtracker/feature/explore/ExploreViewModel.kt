package com.alfifi.tvtracker.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Loads the explore feed.
 *
 * The four sections are fetched concurrently — the feed is only useful when it arrives as a whole,
 * and the sections are independent enough that one slow request must not hold back the others.
 */
@HiltViewModel
class ExploreViewModel @Inject constructor(
    private val repository: ExploreRepository,
    appPreferences: AppPreferencesSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    init {
        load(MediaKind.MOVIE)
        // Both languages shape the rows: the titles and, when they differ, the posters. A change
        // has to drop what is on screen instead of waiting for the cache TTL to expire.
        viewModelScope.launch {
            appPreferences.preferences
                .map { it.titleLanguage to it.posterLanguage }
                .distinctUntilChanged()
                .drop(1)
                .collect { load(_uiState.value.kind) }
        }
    }

    /** Switches the whole feed between movies and series. */
    fun onKindSelected(kind: MediaKind) {
        if (kind == _uiState.value.kind) return
        _uiState.update { it.copy(kind = kind, sections = emptyList(), loading = true, failed = false) }
        load(kind)
    }

    /** Collapses or expands one section. */
    fun onToggleSection(type: ExploreSectionType) {
        _uiState.update { state ->
            state.copy(
                sections = state.sections.map { section ->
                    if (section.type == type) section.copy(collapsed = !section.collapsed) else section
                },
            )
        }
    }

    /** Reloads the feed for the current kind. */
    fun refresh() {
        load(_uiState.value.kind)
    }

    private var loadJob: Job? = null

    private fun load(kind: MediaKind) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(kind = kind, loading = it.sections.isEmpty(), failed = false) }
            repository.feed(kind)
                .catch {
                    // A failing feed degrades to the retry state; nothing is blanked otherwise.
                    _uiState.update { it.copy(loading = false, failed = true) }
                }
                .collect { sections -> applySections(kind, sections) }
        }
    }

    /**
     * The repository may emit twice (rows as published, then rows with localized posters), so the
     * state is updated in place: the rows already on screen stay, the collapsed flags survive, and
     * the loading flag only clears once real rows arrive.
     */
    private fun applySections(kind: MediaKind, sections: List<ExploreSection>) {
        val byType = sections.associateBy { it.type }
        _uiState.update { state ->
            val collapsed = state.sections.associate { it.type to it.collapsed }
            // The same title is often both trending and newly released; show it once, in the
            // first section that carries it, instead of repeating it down the feed.
            val seen = mutableSetOf<String>()
            val rows = ExploreSectionType.entries.map { type ->
                val section = byType[type]
                val items = section?.items.orEmpty().filter { item ->
                    seen.add(item.mediaType + ":" + item.mediaId)
                }
                ExploreSectionState(
                    type = type,
                    items = items,
                    loading = false,
                    failed = section == null,
                    collapsed = collapsed[type] ?: false,
                    airsToday = type == ExploreSectionType.NEW_RELEASES &&
                        kind == MediaKind.SERIES,
                )
            }
            state.copy(
                kind = kind,
                sections = rows,
                loading = false,
                failed = sections.isEmpty() || sections.all { it.items.isEmpty() },
            )
        }
    }
}
