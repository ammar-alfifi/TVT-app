package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary

/** The one place the screen should offer next: season, episode, and its title when known. */
data class NextUp(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String?,
)

/** Answers the one question the episode list makes hard: which episode is next. */
object EpisodeResume {

    /**
     * Where watching resumes: the first hole in the earliest season that is not finished yet.
     *
     * Earlier the app could only answer this from the library rail; the show's own screen asked
     * the user to pick a season and hunt for the row. Specials (season 0) are not part of the main
     * run and are skipped, like everywhere else. Only the episode number is needed, so a season
     * that was never opened can still be resumed — its name is added when [loadedEpisodes] has it.
     */
    fun nextUp(
        seasons: List<SeasonSummary>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        loadedEpisodes: Map<Int, SeasonDetails> = emptyMap(),
    ): NextUp? {
        seasons
            .asSequence()
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }
            .forEach { summary ->
                val seasonStates = states[summary.seasonNumber].orEmpty()
                // The first hole is the answer; a season with none is done, whatever its size.
                val next = (1..summary.episodeCount).firstOrNull {
                    seasonStates[it]?.isWatched != true
                } ?: return@forEach
                return NextUp(
                    seasonNumber = summary.seasonNumber,
                    episodeNumber = next,
                    episodeName = loadedEpisodes[summary.seasonNumber]
                        ?.episodes
                        ?.firstOrNull { it.episodeNumber == next }
                        ?.name
                        ?.takeIf { it.isNotBlank() },
                )
            }
        return null
    }
}
