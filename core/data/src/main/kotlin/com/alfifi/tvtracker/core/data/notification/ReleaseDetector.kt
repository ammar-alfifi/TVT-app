package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A full release snapshot of every followed series: a successful first check records a baseline,
 * later checks announce *every* newly released episode, and an episode already in the watch log is
 * never announced.
 */
@Singleton
class ReleaseDetector @Inject constructor(
    private val source: ShowSnapshotSource,
    private val watched: WatchedEpisodeSource,
    private val clock: Clock,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Suppress("LongMethod", "CyclomaticComplexMethod") // one pass per show, with explicit early exits.
    suspend fun detect(
        follows: List<FollowedTitle>,
        cursors: Map<String, SourceCursor>,
    ): DetectionResult {
        val shows = follows.filter { it.mediaType == TV }
        if (shows.isEmpty()) return DetectionResult()
        val snapshots = shows.mapParallel(PARALLEL_LIMIT) { follow ->
            runCatching { fetch(follow) }.getOrNull() to follow
        }
        val candidates = mutableListOf<NotificationCandidate>()
        val advanced = mutableListOf<SourceCursor>()
        val watchedCache = mutableMapOf<Long, Set<String>>()
        var failures = 0
        var nextAirAt: Long? = null

        snapshots.forEach { (snapshot, follow) ->
            if (snapshot == null) {
                failures++
                return@forEach
            }
            val (show, episodes) = snapshot
            val key = cursorKey(follow.mediaId)
            val now = clock.millis()
            val old = cursors[key]?.let { runCatching { json.decodeFromString<ReleaseBaseline>(it.value) }.getOrNull() }
            val watched = watchedCache.getOrPut(follow.mediaId) {
                watched.codes(follow.mediaId)
            }
            val aired = episodes.filter { released(it, now) }
            val upcoming = episodes.firstNotNullOfOrNull { episode ->
                val at = parse(episode.airDate)?.takeIf { it > now && it - now <= UPCOMING_WINDOW }
                at?.let { episode to it }
            } ?: show.next?.let { next ->
                parse(next.airDate)?.takeIf { it > now && it - now <= UPCOMING_WINDOW }
                    ?.let { next to it }
            }
            upcoming?.second?.let { nextAirAt = minOf(nextAirAt ?: it, it) }
            show.next?.let { next ->
                parse(next.airDate)?.takeIf { it > now }?.let { nextAirAt = minOf(nextAirAt ?: it, it) }
            }

            if (old == null) {
                advanced += SourceCursor(
                    key = key,
                    value = json.encodeToString(
                        ReleaseBaseline(
                            known = aired.map(::code).toSet().toList(),
                            seasons = aired.map { it.season }.distinct(),
                            announced = mapOf(
                                UPCOMING_PREFIX to (upcoming?.second ?: 0L),
                            ),
                        ),
                    ),
                    updatedAt = now,
                )
                return@forEach
            }

            val fresh = aired.filter { code(it) !in old.known && code(it) !in watched }
            fresh.forEach { episode ->
                val seasonPremiere = episode.number == 1 && episode.season !in old.seasons
                val episodeKey = episodeKey(follow.mediaId, episode)
                val body = EventPayload.Episode(
                    episodeId = episode.id,
                    title = episode.title,
                    season = episode.season,
                    number = episode.number,
                    seasonTotal = show.seasons.firstOrNull { it.number == episode.season }?.episodeCount,
                    airAt = parse(episode.airDate),
                    released = true,
                    showTitle = show.title.ifBlank { follow.title },
                    artPath = show.posterPath ?: follow.posterPath,
                )
                if (follow.notifyEpisodes || seasonPremiere && follow.notifyPremieres) {
                    val kind = if (seasonPremiere && follow.notifyPremieres) {
                        NotificationKind.SEASON_PREMIERE
                    } else {
                        NotificationKind.NEW_EPISODE
                    }
                    candidates += NotificationCandidate(
                        key = eventKey(episodeKey),
                        kind = kind,
                        target = EventTarget.Media(follow.mediaId, TV),
                        payload = body,
                        occurredAt = parse(episode.airDate) ?: now,
                        priority = if (seasonPremiere) NotificationPriority.HIGH else NotificationPriority.NORMAL,
                    )
                }
            }

            if (follow.notifyUpcoming && upcoming != null) {
                val (episode, airAt) = upcoming
                val previous = old.announced[UPCOMING_PREFIX]
                val changed = previous != null && previous > 0 && previous != airAt
                val keyOfUpcoming = "upcoming_${follow.mediaId}_${code(episode)}" +
                    if (changed) "_$airAt" else ""
                candidates += NotificationCandidate(
                    key = eventKey(keyOfUpcoming),
                    kind = NotificationKind.UPCOMING_EPISODE,
                    target = EventTarget.Media(follow.mediaId, TV),
                    payload = EventPayload.Episode(
                        episodeId = episode.id,
                        title = episode.title,
                        season = episode.season,
                        number = episode.number,
                        seasonTotal = show.seasons.firstOrNull { it.number == episode.season }?.episodeCount,
                        airAt = airAt,
                        released = false,
                        showTitle = show.title.ifBlank { follow.title },
                        artPath = show.posterPath ?: follow.posterPath,
                    ),
                    occurredAt = airAt,
                    priority = if (airAt - now <= HIGH_WINDOW) {
                        NotificationPriority.HIGH
                    } else {
                        NotificationPriority.NORMAL
                    },
                    replaces = if (changed) {
                        eventKey("upcoming_${follow.mediaId}_${code(episode)}")
                    } else {
                        null
                    },
                )
            }

            if (follow.notifyPremieres) {
                show.seasons.filter { season ->
                    val at = parse(season.airDate)
                    at != null && at > now && season.number > (old.seasons.maxOrNull() ?: 0)
                }.forEach { season ->
                    val at = requireNotNull(parse(season.airDate))
                    candidates += NotificationCandidate(
                        key = eventKey("season_announced_${follow.mediaId}_${season.number}"),
                        kind = NotificationKind.SEASON_ANNOUNCED,
                        target = EventTarget.Media(follow.mediaId, TV),
                        payload = EventPayload.Season(
                            season = season.number,
                            airAt = at,
                            showTitle = show.title.ifBlank { follow.title },
                            artPath = show.posterPath ?: follow.posterPath,
                        ),
                        occurredAt = now,
                        priority = NotificationPriority.LOW,
                    )
                }
            }

            advanced += SourceCursor(
                key = key,
                value = json.encodeToString(
                    ReleaseBaseline(
                        known = (old.known + aired.map(::code)).distinct(),
                        seasons = (old.seasons + aired.map { it.season }).distinct(),
                        announced = mapOf(UPCOMING_PREFIX to (upcoming?.second ?: 0L)),
                    ),
                ),
                updatedAt = now,
            )
        }
        return DetectionResult(candidates, advanced, failures > 0, nextAirAt)
    }

    private suspend fun fetch(
        follow: FollowedTitle,
    ): Pair<com.alfifi.tvtracker.core.domain.notification.ShowSnapshot, List<EpisodeSnapshot>> {
        val show = source.show(follow.mediaId)
        val seasons = show.seasons
            .sortedByDescending { it.number }
            .take(SEASON_LIMIT)
        val episodes = seasons.flatMap { season ->
            runCatching { source.episodes(follow.mediaId, season.number) }.getOrDefault(emptyList())
        }.distinctBy { code(it) }
        return show to episodes
    }

    private fun released(episode: EpisodeSnapshot, now: Long): Boolean =
        parse(episode.airDate)?.let { it <= now } ?: false

    private fun parse(date: String?): Long? = date?.let { AirTimeFormatter.parseAirdate(it, clock.zone) }

    private fun code(episode: EpisodeSnapshot): String = "S${episode.season}E${episode.number}"

    private fun episodeKey(mediaId: Long, episode: EpisodeSnapshot): String =
        "episode_${mediaId}_${code(episode)}"

    // Legacy keys stay valid dedupe aliases across the migration; no old row is re-announced.
    private fun eventKey(raw: String): EventKey = EventKey.reading(raw)

    private fun cursorKey(mediaId: Long): String = "release:$mediaId"

    @Serializable
    private data class ReleaseBaseline(
        val known: List<String> = emptyList(),
        val seasons: List<Int> = emptyList(),
        val announced: Map<String, Long> = emptyMap(),
    )

    private companion object {
        const val TV = "tv"
        const val PARALLEL_LIMIT = 2
        const val SEASON_LIMIT = 3
        const val UPCOMING_PREFIX = "upcoming"
        const val UPCOMING_WINDOW = 24 * 60 * 60 * 1000L
        const val HIGH_WINDOW = 6 * 60 * 60 * 1000L
    }
}
