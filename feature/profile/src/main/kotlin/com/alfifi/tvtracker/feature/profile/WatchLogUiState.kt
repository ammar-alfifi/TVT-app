package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.WatchLogEntry

/** Kind filter of the watch log; a whole series and one of its episodes are different entries. */
enum class WatchLogFilter {
    ALL,
    MOVIES,
    SERIES,
    ANIME,
    EPISODES,
}

/**
 * State of the watch-log screen, now part of the account tab.
 *
 * The log is a projection of the watched flags: moving a viewing changes the flag's date and
 * removing one clears the flag, so the library's «تمت المشاهدة» stays the same single truth.
 */
data class WatchLogUiState(
    val entries: List<WatchLogEntry> = emptyList(),
    val filter: WatchLogFilter = WatchLogFilter.ALL,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    /** A corrective write was refused; the screen announces it once. */
    val writeFailed: Boolean = false,
) {

    /** The log narrowed to one kind of viewing. */
    val visible: List<WatchLogEntry>
        get() = when (filter) {
            WatchLogFilter.ALL -> entries
            WatchLogFilter.MOVIES -> entries.filter { it.isMovie }
            WatchLogFilter.SERIES -> entries.filter { it.isSeries && !it.isAnime }
            WatchLogFilter.ANIME -> entries.filter { !it.isEpisode && it.isAnime }
            WatchLogFilter.EPISODES -> entries.filter { it.isEpisode }
        }
}
