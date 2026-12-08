package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import java.time.ZoneId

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
     * Air dates are indexed once per season: looking each episode's date up inside the episode loop
     * made this O(episodes²) for every season, on a value the screen reads while scrolling.
     */
    fun nextUp(
        seasons: List<SeasonSummary>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        loadedEpisodes: Map<Int, SeasonDetails> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): NextUp? {
        val airDates: Map<Int, Map<Int, String?>> = loadedEpisodes.mapValues { (_, season) ->
            season.episodes.associate { it.episodeNumber to it.airDate }
        }
        seasons
            .asSequence()
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }
            .forEach { summary ->
                val seasonStates = states[summary.seasonNumber].orEmpty()
                val seasonAirDates = airDates[summary.seasonNumber]
                val loaded = loadedEpisodes[summary.seasonNumber]
                // The first hole is the answer; a season with none is done, whatever its size. An
                // announced episode is not a hole: the card offered it, and one tap marked a
                // viewing that had not happened yet.
                val next = (1..summary.episodeCount).firstOrNull { number ->
                    seasonStates[number]?.isWatched != true &&
                        hasAired(seasonAirDates?.get(number), now, zone)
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

    /**
     * Whether the hole can be watched. A season the screen has not loaded has no air dates, and
     * «undated» must not hide a real episode — only a date in the future does.
     */
    private fun hasAired(airDate: String?, now: Long, zone: ZoneId): Boolean {
        airDate ?: return true
        return AirTimeFormatter.hasAired(airDate, now, zone)
    }
}
