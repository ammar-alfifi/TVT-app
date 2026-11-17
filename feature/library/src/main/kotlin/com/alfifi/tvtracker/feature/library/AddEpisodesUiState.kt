package com.alfifi.tvtracker.feature.library

/** Which step of the episode picker is on screen: pick a show, pick a season, pick episodes. */
enum class EpisodePickerStep { SHOWS, SEASONS, EPISODES }

/** A series that can be opened: either a search hit or one already sitting in this list. */
data class EpisodeShowOption(
    val mediaId: Long,
    val title: String,
    val year: String? = null,
    val posterPath: String? = null,
    val inList: Boolean = false,
)

/** One season of a series, with its own IMDb-style count and whether it is already in the list. */
data class EpisodeSeasonOption(
    val number: Int,
    val title: String,
    val episodeCount: Int,
    val posterPath: String? = null,
    val added: Boolean = false,
)

/** One episode of the open season. [added] items stay visible but cannot be selected twice. */
data class EpisodeOption(
    val number: Int,
    val title: String,
    val airDate: String? = null,
    val stillPath: String? = null,
    val added: Boolean = false,
)

/**
 * State of the "episodes & seasons" part of the add sheet.
 *
 * The flow is one screen at a time (show → seasons → episodes) so the back affordance is always
 * explicit, instead of the old "expand" mode that silently replaced the search results.
 */
data class AddEpisodesUiState(
    val listId: Long = 0L,
    val step: EpisodePickerStep = EpisodePickerStep.SHOWS,
    val query: String = "",
    val searching: Boolean = false,
    val results: List<EpisodeShowOption> = emptyList(),
    /** A failed search must not be mistaken for a valid «no results» answer. */
    val searchFailed: Boolean = false,
    val inListShows: List<EpisodeShowOption> = emptyList(),
    val show: EpisodeShowOption? = null,
    val seasons: List<EpisodeSeasonOption> = emptyList(),
    val season: EpisodeSeasonOption? = null,
    val episodes: List<EpisodeOption> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val selected: Set<Int> = emptySet(),
    val message: String? = null,
    /** The message is a failure: the banner draws it in the error container, not with a tick. */
    val messageFailed: Boolean = false,
) {
    /** Episodes that are not in the list yet — the only ones worth selecting. */
    val selectable: List<EpisodeOption> get() = episodes.filterNot { it.added }

    val canConfirm: Boolean get() = selected.isNotEmpty()

    val allSelected: Boolean
        get() = selectable.isNotEmpty() && selectable.all { it.number in selected }

    val addedSeasonCount: Int get() = seasons.count { it.added }

    val addedEpisodeCount: Int get() = episodes.count { it.added }
}
