package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import java.time.ZoneId

/**
 * Seasons of the sealed spine whose every **aired** episode is watched.
 *
 * «Aired» is the air date in the past, or no date at all: TMDB leaves the date empty for
 * announced episodes, and hiding those would make a real episode vanish. A future episode is not
 * part of the requirement, so an episode ticked ahead of time cannot complete a season before it
 * airs and cannot block one after it does. A season with no aired episode is never complete.
 *
 * Rows outside the spine never reach this function (the query reads `episode_numbers`), but they
 * are still counted by the watched counters, which do not read the spine at all.
 */
internal fun List<SpineCompletionRow>.completedSeasonsCount(
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Int = filter { AirTimeFormatter.hasAired(it.airDate, now, zone) }
    .groupBy { Triple(it.showId, it.mediaType, it.season) }
    .count { (_, episodes) -> episodes.all { it.isWatched } }

/**
 * Whether this episode counts toward its series' completion: a regular season (not specials),
 * and — once the season has a sealed spine — a number inside that spine. The same predicate
 * [com.alfifi.tvtracker.core.database.dao.EpisodeDao.countWatched] applies to the watched count.
 */
internal suspend fun SeasonNumberingDao.countsTowardCompletion(
    showId: Long,
    mediaType: String,
    season: Int,
    episode: Int,
): Boolean = when {
    season <= 0 -> false
    seal(showId, mediaType, season)?.sealedAt == null -> true
    else -> numbers(showId, mediaType, season).any { it.episode == episode }
}
