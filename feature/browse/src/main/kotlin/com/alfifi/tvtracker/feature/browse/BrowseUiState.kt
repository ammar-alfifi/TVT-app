package com.alfifi.tvtracker.feature.browse

import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.WatchProvider

/** Primary browse tabs: discover movies, series, the independent anime category, and trending. */
enum class BrowseTab {
    MOVIES,
    SERIES,
    ANIME,
    TRENDING,
    ;

    companion object {
        fun fromFilters(filters: BrowseFilters): BrowseTab = when {
            filters.mode == BrowseMode.TRENDING -> TRENDING
            filters.animeOnly -> ANIME
            filters.kind == MediaKind.SERIES -> SERIES
            else -> MOVIES
        }
    }
}

/** Immutable UI state for the browse screen (paging state is provided separately). */
data class BrowseUiState(
    val tab: BrowseTab = BrowseTab.MOVIES,
    val filters: BrowseFilters = BrowseFilters(),
    val genres: List<Genre> = emptyList(),
    val providers: List<WatchProvider> = emptyList(),
    val genresFailed: Boolean = false,
    val providersFailed: Boolean = false,
    val metadataLoading: Boolean = false,
)
