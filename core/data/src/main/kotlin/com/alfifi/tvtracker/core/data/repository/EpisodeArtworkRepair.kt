package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.data.webimport.ensureShowNamed
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finishes what a cut-short import started.
 *
 * A backup payload carries an episode's date, score, heart and review, but never its name or its
 * still — those come from the season endpoint after the rows are written. If the app is closed, the
 * process killed, or the network drops before that pass ends, the rows stay bare and every screen
 * that draws an episode falls back to the series poster with no title. This pass closes the gap on
 * a later launch, one season request per (show, season) that still needs it.
 */
@Singleton
class EpisodeArtworkRepair @Inject constructor(
    private val episodeDao: EpisodeDao,
    private val userMediaDao: UserMediaDao,
    private val detailsRepository: DetailsRepository,
) {

    /** Fills every bare row it can reach this pass; returns how many were written. */
    suspend fun repair(limit: Int = DEFAULT_LIMIT): Int {
        var total = 0
        var pages = 0
        var progress = true
        while (progress && pages < MAX_PAGES) {
            pages++
            val missing = episodeDao.missingArtwork(
                limit = limit.coerceAtLeast(1),
                // «No listing behind this row» is a fact with an expiry: a season can be re-sealed
                // (the store gains an episode, TMDB splits one), so the stamp is retried, not final.
                retryBefore = System.currentTimeMillis() - RETRY_AFTER_MILLIS,
            )
            // The card joins the episode to its series; a series with no row shows as «مسلسل».
            missing.map { row -> row.showId to row.mediaType }
                .distinct()
                .mapParallel(SEASON_CONCURRENCY) { (showId, mediaType) ->
                    userMediaDao.ensureShowNamed(detailsRepository, showId, mediaType)
                }
            val perSeason = missing.groupBy { row -> row.showId to row.season }.toList()
            val written = perSeason.mapParallel(SEASON_CONCURRENCY) { (key, rows) ->
                repairSeason(showId = key.first, season = key.second, rows = rows)
            }.sum()
            total += written
            // Nothing moved: the API is refusing this batch. Leave the rest for the next launch
            // instead of asking the same 200 rows forever.
            progress = written > 0
        }
        return total
    }

    private suspend fun repairSeason(
        showId: Long,
        season: Int,
        rows: List<EpisodeEntity>,
    ): Int {
        val details = runCatching { detailsRepository.season(showId, season) }
            .onFailure { Timber.w(it, "تعذّر إكمال بيانات حلقات المسلسل %s الموسم %s", showId, season) }
            .getOrNull() ?: return 0
        val byNumber = details.episodes.associateBy { it.episodeNumber }
        var written = 0
        rows.forEach { row ->
            val match = byNumber[row.episode]
            if (match == null) {
                // The spine knows the number but no listing backs it: stamp the attempt so the
                // next launch does not ask for this row again. A later re-seal can clear it.
                episodeDao.upsertAll(listOf(row.copy(noMetadataAt = System.currentTimeMillis())))
                return@forEach
            }
            val title = match.name?.takeIf { it.isNotBlank() } ?: row.title
            val still = match.stillPath?.takeIf { it.isNotBlank() } ?: row.stillPath
            if (title == row.title && still == row.stillPath) return@forEach
            episodeDao.upsertAll(
                listOf(
                    row.copy(
                        title = title,
                        stillPath = still,
                        seasonTotal = row.seasonTotal ?: details.numbers.size.takeIf { it > 0 },
                        // The listing answered after all: drop the «nothing to show» stamp so a
                        // later gap (a missing still) is still repairable.
                        noMetadataAt = null,
                    ),
                ),
            )
            written++
        }
        return written
    }

    private companion object {
        /** How long a «no listing behind this row» stamp is trusted before asking again. */
        const val RETRY_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000

        /** One launch repairs a large history; the pass stops on its own. */
        const val DEFAULT_LIMIT = 200

        /**
         * Pages per pass. A 1049-episode backup needs five; the ceiling only stops a pathological
         * library from turning a launch into an unbounded crawl.
         */
        const val MAX_PAGES = 12

        /** Season requests in flight at once — the same politeness as the import itself. */
        const val SEASON_CONCURRENCY = 6
    }
}
