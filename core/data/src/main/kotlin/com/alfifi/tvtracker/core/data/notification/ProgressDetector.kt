package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventStatus
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationTime
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.coroutines.flow.first
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import com.alfifi.tvtracker.core.domain.notification.EventPayload.Episode as EpisodeFact

/** Local-only backlog reminders and the opt-in weekly digest: no network, no invented episodes. */
@Singleton
class ProgressDetector @Inject constructor(
    private val episodeDao: EpisodeDao,
    private val userMediaDao: UserMediaDao,
    private val events: NotificationStore,
    private val clock: Clock,
) {
    @Suppress("LongMethod") // two independent local passes with their own cadence rules.
    suspend fun detect(
        cursors: Map<String, SourceCursor>,
        preferencesEnabled: Boolean,
        digestEnabled: Boolean,
    ): DetectionResult {
        val now = clock.millis()
        val zone = clock.zone
        val weekStart = NotificationTime.startOfLocalWeek(now, zone)
        val weekKey = NotificationTime.weekKey(now, zone)
        val candidates = mutableListOf<NotificationCandidate>()
        val advanced = mutableListOf<SourceCursor>()

        if (preferencesEnabled) {
            val cursor = cursors[BACKLOG_CURSOR]
            val lastWeek = cursor?.value?.toLongOrNull()
            if (lastWeek == null || lastWeek != weekStart) {
                val watched = episodeDao.observeWatched().first()
                    .map { "${it.showId}:S${it.season}E${it.episode}" }.toSet()
                val kinds = listOf(
                    NotificationKind.NEW_EPISODE.raw,
                    NotificationKind.SEASON_PREMIERE.raw,
                )
                val unwatched = events.activeEvents(kinds)
                    .filter { it.status == EventStatus.ACTIVE && !it.isWatched(watched) }
                unwatched.groupBy { (it.target as? EventTarget.Media)?.mediaId ?: 0L }
                    .filterKeys { it != 0L }
                    .forEach { (showId, rows) ->
                        val latest = rows.maxByOrNull { it.occurredAt } ?: return@forEach
                        val fact = latest.payload as? EpisodeFact ?: return@forEach
                        candidates += NotificationCandidate(
                            key = EventKey.reading("backlog_$showId" + "_$weekKey"),
                            kind = NotificationKind.BACKLOG,
                            target = EventTarget.Media(showId, TV),
                            payload = EpisodeFact(
                                episodeId = fact.episodeId,
                                title = fact.title,
                                season = fact.season,
                                number = fact.number,
                                seasonTotal = fact.seasonTotal,
                                airAt = fact.airAt,
                                released = true,
                                showTitle = fact.showTitle,
                                artPath = fact.artPath,
                            ),
                            occurredAt = now,
                            priority = NotificationPriority.LOW,
                        )
                    }
                advanced += SourceCursor(BACKLOG_CURSOR, weekStart.toString(), now)
            }
        }

        if (digestEnabled) {
            val cursor = cursors[DIGEST_CURSOR]
            val lastWeek = cursor?.value?.toLongOrNull()
            if (lastWeek == null || lastWeek != weekStart) {
                val episodes = episodeDao.countWatchedSince(weekStart)
                val movies = userMediaDao.countWatchedMoviesSince(weekStart)
                if (episodes + movies > 0) {
                    candidates += NotificationCandidate(
                        key = EventKey.reading("digest_$weekKey"),
                        kind = NotificationKind.WEEKLY_DIGEST,
                        target = EventTarget.None,
                        payload = EventPayload.Week(weekKey, episodes, movies),
                        occurredAt = now,
                        priority = NotificationPriority.LOW,
                    )
                }
                advanced += SourceCursor(DIGEST_CURSOR, weekStart.toString(), now)
            }
        }
        return DetectionResult(candidates, advanced)
    }

    private fun NotificationEvent.isWatched(watched: Set<String>): Boolean {
        val fact = payload as? EpisodeFact
        val media = target as? EventTarget.Media
        return when {
            fact == null || media == null -> true
            else -> "${media.mediaId}:S${fact.season}E${fact.number}" in watched
        }
    }

    private companion object {
        const val TV = "tv"
        const val BACKLOG_CURSOR = "progress.backlog.week"
        const val DIGEST_CURSOR = "progress.digest.week"
    }
}
