package com.alfifi.tvtracker.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
        // The feed is fetched in the title language; a change has to drop the rows already on
        // screen instead of waiting for the cache TTL to expire.
        viewModelScope.launch {
            appPreferences.preferences
                .map { it.titleLanguage }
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

    private fun load(kind: MediaKind) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, failed = false) }
            val sections = loadSections(kind)
            _uiState.update { state ->
                state.copy(
                    kind = kind,
                    sections = sections,
                    loading = false,
                    failed = sections.isNotEmpty() && sections.all { it.failed },
                )
            }
        }
    }

    private suspend fun loadSections(kind: MediaKind): List<ExploreSectionState> = coroutineScope {
        ExploreSectionType.entries
            .map { type ->
                async {
                    // A failing section degrades to an empty row: the other sections still show.
                    val outcome = runCatching { repository.section(type, kind) }
                    ExploreSectionState(
                        type = type,
                        items = outcome.getOrDefault(emptyList()),
                        loading = false,
                        failed = outcome.isFailure,
                        airsToday = type == ExploreSectionType.NEW_RELEASES &&
                            kind == MediaKind.SERIES,
                    )
                }
            }
            .awaitAll()
    }
}
