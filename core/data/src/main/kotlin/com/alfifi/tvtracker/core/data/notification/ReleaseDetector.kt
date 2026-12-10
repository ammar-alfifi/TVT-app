package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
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
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trakt's release detector. A first successful check records a baseline and announces nothing; later
 * checks announce every release that is still ahead of the user (the delivery offset decides *when*
 * the notification appears) plus episodes that aired since the last check. An episode already in the
 * watch log is never announced, for a show or for a movie in the plan-to-watch list.
 */
@Singleton
@Suppress("TooManyFunctions") // one pass per source family (series, movies) with small helpers.
class ReleaseDetector @Inject constructor(
    private val shows: ShowSnapshotSource,
    private val watched: WatchedEpisodeSource,
    private val movies: MovieReleaseSource,
    private val clock: Clock,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun detect(
        follows: List<FollowedTitle>,
        cursors: Map<String, SourceCursor>,
    ): DetectionResult {
        val series = detectSeries(follows.filter { it.mediaType == TV }, cursors)
        val films = detectMovies(cursors)
        return DetectionResult(
            candidates = series.candidates + films.candidates,
            cursors = series.cursors + films.cursors,
            failed = series.failed || films.failed,
            nextAirAt = listOfNotNull(series.nextAirAt, films.nextAirAt).minOrNull(),
        )
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "TooGenericExceptionCaught")
    private suspend fun detectSeries(
        follows: List<FollowedTitle>,
        cursors: Map<String, SourceCursor>,
    ): DetectionResult {
        if (follows.isEmpty()) return DetectionResult()
        val snapshots = follows.mapParallel(PARALLEL_LIMIT) { follow ->
            try {
                fetch(follow) to follow
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                null to follow
            }
        }
        val candidates = mutableListOf<NotificationCandidate>()
        val advanced = mutableListOf<SourceCursor>()
        val watchedCache = mutableMapOf<Long, Set<String>>()
        var failures = 0
        var nextAirAt: Long? = null
        val now = clock.millis()

        snapshots.forEach { (snapshot, follow) ->
            if (snapshot == null) {
                failures++
                return@forEach
            }
            val (show, episodes, seasonFailed) = snapshot
            if (seasonFailed) failures++
            val key = cursorKey(follow.mediaId)
            val baseline = cursors[key]?.takeIf { it.primed }?.value
                ?.let { runCatching { json.decodeFromString<Baseline>(it) }.getOrNull() }
            val watched = watchedCache.getOrPut(follow.mediaId) { watched.codes(follow.mediaId) }
            val aired = episodes.filter { airAt(it)?.let { at -> at <= now } == true }
            val ahead = episodes.filter { episode ->
                val at = airAt(episode) ?: return@filter false
                at > now && at - now <= FUTURE_WINDOW
            }
            ahead.firstOrNull()?.let { episode ->
                nextAirAt = minOf(nextAirAt ?: Long.MAX_VALUE, requireNotNull(airAt(episode)))
            }

            if (baseline == null) {
                // An incomplete first sight must not become the baseline: the missing
                // season's aired episodes would read as fresh releases next scan.
                if (!seasonFailed) {
                    advanced += cursor(
                        key,
                        Baseline(known = aired.map(::code).distinct(), numbering = NUMBERING),
                        now,
                    )
                }
                return@forEach
            }
            if (seasonFailed) {
                // Keep the old baseline untouched: advancing from a partial episode list
                // would announce the missing season's old episodes as new next scan.
                return@forEach
            }

            // A different numbering means every remembered code describes another episode (or
            // none): re-prime silently instead of announcing a season's worth of false releases.
            // The identity of the notification (`EventKey` with `S{n}E{m}`) is unchanged.
            if (baseline.numbering != NUMBERING) {
                advanced += cursor(
                    key,
                    Baseline(known = aired.map(::code).distinct(), numbering = NUMBERING),
                    now,
                )
                return@forEach
            }

            val fresh = aired.filter { code(it) !in baseline.known && code(it) !in watched }
            candidates += (fresh + ahead.filter { code(it) !in watched })
                .mapNotNull { episode -> episodeCandidate(episode, follow, show, now) }

            advanced += cursor(
                key,
                Baseline(known = (baseline.known + aired.map(::code)).distinct(), numbering = NUMBERING),
                now,
            )
        }
        return DetectionResult(candidates, advanced, failures > 0, nextAirAt)
    }

    private suspend fun detectMovies(cursors: Map<String, SourceCursor>): DetectionResult {
        // Like detectSeries above: cancellation propagates instead of posing as a failed scan.
        val releases = runCatchingCancellable { movies.watchlist() }.getOrNull()
        return when {
            releases == null -> DetectionResult(failed = true)
            releases.isEmpty() -> DetectionResult()
            else -> movieReleases(releases, cursors)
        }
    }

    private fun movieReleases(
        releases: List<MovieRelease>,
        cursors: Map<String, SourceCursor>,
    ): DetectionResult {
        val now = clock.millis()
        val baseline = cursors[MOVIE_CURSOR]?.takeIf { it.primed }?.value
            ?.let { runCatching { json.decodeFromString<Baseline>(it) }.getOrNull() }
        val dated = releases.mapNotNull { release ->
            AirTimeFormatter.parseAirdate(release.releaseDate, clock.zone)?.let { release to it }
        }
        return if (baseline == null) primeMovies(dated, now) else movieCandidates(dated, baseline, now)
    }

    private fun movieCandidates(
        dated: List<Pair<MovieRelease, Long>>,
        baseline: Baseline,
        now: Long,
    ): DetectionResult {
        val candidates = dated.mapNotNull { pair ->
            val (release, at) = pair
            val code = movieCode(release.id, at)
            val fresh = at <= now && at >= now - PAST_WINDOW
            val ahead = at > now && at - now <= FUTURE_WINDOW
            if (!fresh && !ahead) return@mapNotNull null
            if (code in baseline.known) return@mapNotNull null
            NotificationCandidate(
                key = EventKey.reading("movie_${release.id}_$at"),
                kind = NotificationKind.MOVIE_RELEASE,
                target = EventTarget(release.id, EventTarget.MOVIE),
                payload = EventPayload.Movie(
                    movieId = release.id,
                    title = release.title,
                    releasedAt = at,
                    artPath = release.posterPath,
                ),
                occurredAt = at,
            )
        }
        val aired = dated.filter { it.second <= now }.map { movieCode(it.first.id, it.second) }
        val advanced = cursor(MOVIE_CURSOR, Baseline((baseline.known + aired).distinct()), now)
        return DetectionResult(
            candidates = candidates,
            cursors = listOf(advanced),
            nextAirAt = dated.map { it.second }.filter { it > now }.minOrNull(),
        )
    }

    private fun primeMovies(dated: List<Pair<MovieRelease, Long>>, now: Long): DetectionResult {
        val known = dated.filter { it.second <= now }.map { movieCode(it.first.id, it.second) }
        return DetectionResult(cursors = listOf(cursor(MOVIE_CURSOR, Baseline(known.distinct()), now)))
    }

    @Suppress("TooGenericExceptionCaught") // a failed season fetch is reported, not thrown
    private suspend fun fetch(follow: FollowedTitle): Triple<ShowSnapshot, List<EpisodeSnapshot>, Boolean> {
        val show = shows.show(follow.mediaId)
        var seasonFailed = false
        val episodes = show.seasons
            .filter { it.number > 0 }
            .sortedByDescending { it.number }
            .take(SEASON_LIMIT)
            .flatMap { season ->
                try {
                    shows.episodes(follow.mediaId, season.number)
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    seasonFailed = true
                    emptyList()
                }
            }
            .distinctBy { code(it) }
        return Triple(show, episodes, seasonFailed)
    }

    private fun episodeCandidate(
        episode: EpisodeSnapshot,
        follow: FollowedTitle,
        show: ShowSnapshot,
        now: Long,
    ): NotificationCandidate? {
        val at = airAt(episode) ?: return null
        return if (at < now - PAST_WINDOW) {
            null
        } else {
            NotificationCandidate(
                key = EventKey.reading("episode_${follow.mediaId}_${code(episode)}"),
                kind = NotificationKind.EPISODE_RELEASE,
                target = EventTarget(follow.mediaId, TV),
                payload = EventPayload.Episode(
                    episodeId = episode.id,
                    season = episode.season,
                    number = episode.number,
                    airAt = at,
                    showTitle = show.title.ifBlank { follow.title },
                    artPath = show.posterPath ?: follow.posterPath,
                ),
                occurredAt = at,
            )
        }
    }

    private fun airAt(episode: EpisodeSnapshot): Long? =
        episode.airDate?.let { AirTimeFormatter.parseAirdate(it, clock.zone) }

    private fun code(episode: EpisodeSnapshot): String = "S${episode.season}E${episode.number}"

    private fun movieCode(mediaId: Long, at: Long): String = "$mediaId@$at"

    private fun cursor(key: String, baseline: Baseline, now: Long): SourceCursor =
        SourceCursor(key = key, value = json.encodeToString(baseline), updatedAt = now)

    private fun cursorKey(mediaId: Long): String = "release:$mediaId"

    @Serializable
    private data class Baseline(
        val known: List<String> = emptyList(),
        /**
         * Which numbering produced [known]. A stored baseline from before the field existed decodes
         * as the empty string and is re-primed once, silently; a change of numbering can never turn
         * an old code into a «new release» notification.
         */
        val numbering: String = "",
    )

    private companion object {
        const val TV = "tv"

        /** Bump whenever the episode numbering source changes; old baselines are re-primed once. */
        const val NUMBERING = "spine-v1"
        const val PARALLEL_LIMIT = 2

        /**
         * Seasons fetched per followed show per cycle (ANIME_SUPPORT Card 8): only the newest
         * two — a 23-season anime must not cost 23 season reads a cycle, and an ordinary show's
         * new episodes only ever land in its newest season.
         */
        const val SEASON_LIMIT = 2
        const val MOVIE_CURSOR = "release:movies"
        const val PAST_WINDOW = 30L * 24 * 60 * 60 * 1000
        const val FUTURE_WINDOW = 7L * 24 * 60 * 60 * 1000
    }
}
