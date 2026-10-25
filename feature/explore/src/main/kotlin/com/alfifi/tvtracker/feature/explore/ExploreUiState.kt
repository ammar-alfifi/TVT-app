package com.alfifi.tvtracker.feature.explore

import androidx.compose.runtime.Immutable
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary

/**
 * Immutable state of the explore screen.
 *
 * The feed keeps one [ExploreSectionState] per section so a single failing row never hides the
 * whole screen, and so every section can be collapsed independently — the same interaction Trakt
 * offers on its «Discover» screen.
 */
@Immutable
data class ExploreUiState(
    val kind: MediaKind = MediaKind.MOVIE,
    val sections: List<ExploreSectionState> = emptyList(),
    /** True while the very first load of the current kind is running. */
    val loading: Boolean = true,
    /** True when every section failed — the screen then shows the retry state. */
    val failed: Boolean = false,
) {
    /** The trending row, used for the header backdrop. */
    val hero: MediaSummary?
        get() = sections.firstOrNull { it.type == ExploreSectionType.TRENDING }?.items?.firstOrNull()
}

/** State of a single explore section (one horizontal row of posters). */
@Immutable
data class ExploreSectionState(
    val type: ExploreSectionType,
    val items: List<MediaSummary> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** Collapsed sections keep their header only — the Trakt behaviour. */
    val collapsed: Boolean = false,
    /**
     * True for a series row about *new episodes today*: the card then shows the airing day
     * instead of the premiere year, which would be decades old.
     */
    val airsToday: Boolean = false,
)
