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
     *
     * An air date never hides a hole: an announced episode is a row the user can record, and the
     * row itself carries the «لم تُعرض بعد» warning. Skipping it here made the card silent about
     * the only episode left, while a tap on the row recorded it anyway.
     */
    fun nextUp(
        seasons: List<SeasonSummary>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        loadedEpisodes: Map<Int, SeasonDetails> = emptyMap(),
    ): NextUp? {
        seasons
            .asSequence()
            .filter { it.seasonNumber > 0 && it.effectiveNumbers.isNotEmpty() }
            .sortedBy { it.seasonNumber }
            .forEach { summary ->
                val seasonStates = states[summary.seasonNumber].orEmpty()
                val loaded = loadedEpisodes[summary.seasonNumber]
                // The first hole is the answer; a season with none is done, whatever its size.
                // The numbers are the spine: a hole is a number the season actually has, never
                // an invented `1..N` range. A loaded season's own numbers outrank the summary's
                // dense fallback — before the seal lands, `effectiveNumbers` invents 1..N for
                // an offset season (1156..1180), and resuming at episode 1 strands the tap.
                val numbers = if (summary.numbers.isEmpty()) {
                    loaded?.numbers?.takeIf { it.isNotEmpty() }
                } else {
                    null
                } ?: summary.effectiveNumbers
                val next = numbers.firstOrNull { number ->
                    seasonStates[number]?.isWatched != true
                } ?: return@forEach
                return NextUp(
                    seasonNumber = summary.seasonNumber,
                    episodeNumber = next,
                    episodeName = loaded
                        ?.episodes
                        ?.firstOrNull { it.episodeNumber == next }
                        ?.name
                        ?.takeIf { it.isNotBlank() },
                )
            }
        return null
    }
}
