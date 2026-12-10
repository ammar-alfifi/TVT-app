package com.alfifi.tvtracker.feature.explore

import androidx.compose.runtime.Immutable
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation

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
    /**
     * The Anime presentation (ANIME_SUPPORT D3): a third segmented choice in Explore only.
     * It is not a kind — [kind] stays binary and carries the underlying feed kind, while this
     * flag scopes the sections to effective anime (Card 1's predicate).
     */
    val animeOnly: Boolean = false,
    /**
     * The Anime tab's origin-country chip (Card 4): a local filter over each row's stored raw
     * origin. Null means «الكل». China/Korea chips exist only while donghua is included (D1).
     */
    val animeCountry: String? = null,
    /** The local «include donghua» setting, for the country chips' visibility. */
    val includeDonghuaInAnime: Boolean = false,
    val sections: List<ExploreSectionState> = emptyList(),
    /** True while the first feed of the current kind is loading — the screen shows skeletons. */
    val loading: Boolean = true,
    /**
     * True while a reload runs behind rows that are already on screen: a pull-to-refresh, or a
     * switch into a kind that was loaded before. Kept apart from [loading] so the two states never
     * fight over the same flag — the skeleton only belongs to the first load, the spinner to the
     * one that has something to keep showing.
     */
    val refreshing: Boolean = false,
    /** True when every section failed — the screen then shows the retry state. */
    val failed: Boolean = false,
    /** One-shot: a reload failed while rows were on screen, so they stayed and the bar reports it. */
    val refreshFailed: Boolean = false,
    /** Independent personalized row; its failure never blanks the editorial feed. */
    val recommendations: RecommendationUiState = RecommendationUiState(),
    /**
     * The pick whose «لماذا هذا؟» sheet is open, or null when it is closed.
     *
     * The sheet is a screen-sized overlay rather than part of the row state: it must survive a
     * feed reload that rewrites [recommendations], and it must close on its own after a hide.
     */
    val reasonSheet: Recommendation? = null,
    /** One-shot outcome for the snackbar; the screen clears it after showing it. */
    val message: ExploreMessage? = null,
) {
    /** The trending row, used for the header backdrop. */
    val hero: MediaSummary?
        get() = sections.firstOrNull { it.type == ExploreSectionType.TRENDING }?.items?.firstOrNull()
}

/** State of the personalized recommendation row. */
@Immutable
data class RecommendationUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val failed: Boolean = false,
    val items: List<Recommendation> = emptyList(),
)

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

/**
 * One-shot outcome the screen reports through its snackbar.
 *
 * Only the hide is announced: it is the one action that removes something the user did not ask to
 * remove from view, so it carries its own «تراجع» instead of relying on a settings screen.
 */
sealed interface ExploreMessage {

    /** The identity of the removed pick, so «تراجع» can put it back in the next ranking. */
    data class RecommendationHidden(
        val mediaType: String,
        val mediaId: Long,
        /** The kind whose ranking lost the pick, so undo reloads that kind, not the current one. */
        val kind: com.alfifi.tvtracker.core.domain.model.MediaKind =
            com.alfifi.tvtracker.core.domain.model.MediaKind.MOVIE,
        /** The segment the pick was hidden from, so undo reloads that segment (anime included). */
        val animeOnly: Boolean = false,
    ) : ExploreMessage
}
