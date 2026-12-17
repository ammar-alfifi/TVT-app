package com.alfifi.tvtracker.core.data.resolver

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.api.TvMazeApi
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * The independent air-date source behind the notification/details fix.
 *
 * TMDB's episode `air_date` is a bare calendar date with no time or zone, and for a show that
 * streams before it airs linearly it records the linear date (a Friday streaming drop listed
 * under Sunday). TVmaze carries both the network-local calendar date (`airdate`) and the actual
 * air instant with its offset (`airstamp`). One read per show returns every season's episodes;
 * callers key it by `(season, episode)` and cross-check it with [reconcileAirDate].
 */
interface EpisodeAirDateSource {
    /** TVmaze episodes keyed by `(season, episode)` for a TMDB show id; empty when unavailable. */
    suspend fun airInfo(mediaId: Long): Map<Pair<Int, Int>, TvMazeEpisodeDto>
}

/**
 * TVmaze-backed [EpisodeAirDateSource], memoized per show for a scan/details-open window. Every
 * network failure answers an empty map: callers then keep the TMDB date exactly as it was before
 * this resolver existed.
 */
@Singleton
class EpisodeAirDateResolver @Inject constructor(
    private val tvMazeApi: TvMazeApi,
    private val ratingsRepository: RatingsRepository,
    private val tmdbApi: TmdbApi,
    private val clock: Clock,
) : EpisodeAirDateSource {
    private val mutex = Mutex()
    private val cache = mutableMapOf<Long, CachedAir>()

    override suspend fun airInfo(mediaId: Long): Map<Pair<Int, Int>, TvMazeEpisodeDto> {
        val cached = mutex.withLock {
            cache[mediaId]?.takeIf { clock.millis() - it.fetchedAt < AIR_CACHE_TTL_MS }?.episodes
        }
        if (cached != null) return cached
        val episodes = fetch(mediaId)
        mutex.withLock {
            if (cache.size >= MAX_CACHED_SHOWS) cache.remove(cache.keys.first())
            cache[mediaId] = CachedAir(episodes, clock.millis())
        }
        return episodes
    }

    private suspend fun fetch(mediaId: Long): Map<Pair<Int, Int>, TvMazeEpisodeDto> {
        val imdbId = ratingsRepository.imdbIdFor(EventTarget.TV, mediaId)?.takeIf { it.isNotBlank() }
            ?: runCatchingCancellable { tmdbApi.show(mediaId).externalIds?.imdbId }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        val show = imdbId?.let { id ->
            runCatchingCancellable { tvMazeApi.lookupShow(id) }.getOrNull()
        }
        val episodes = show?.let {
            runCatchingCancellable { tvMazeApi.episodes(it.id) }.getOrDefault(emptyList())
        }
        return episodes?.mapNotNull { episode -> episode.airKey()?.let { key -> key to episode } }
            .orEmpty()
            .toMap()
    }

    private data class CachedAir(
        val episodes: Map<Pair<Int, Int>, TvMazeEpisodeDto>,
        val fetchedAt: Long,
    )

    private companion object {
        /** Long enough to share one show's answer across a details open and the next scan. */
        const val AIR_CACHE_TTL_MS = 10 * 60 * 1000L
        const val MAX_CACHED_SHOWS = 16
    }
}

/** The two shapes a caller may need: date-only for rows/seals, instant for delivery scheduling. */
data class AirDateChoice(
    /** Corrected `yyyy-MM-dd` for display and stored spine dates; TMDB's value when not trusted. */
    val displayDate: String?,
    /** Air instant (or the original date-only value) for the notification scheduler. */
    val schedulingDate: String?,
)

/** Regular numbered episodes only; specials (season 0, or a null number) never lend a date. */
internal fun TvMazeEpisodeDto.airKey(): Pair<Int, Int>? =
    season?.takeIf { it >= 1 }?.let { validSeason ->
        number?.let { episodeNumber -> validSeason to episodeNumber }
    }

/**
 * Decides the air date to use for one episode.
 *
 * TVmaze is trusted only when its instant and TMDB's date describe the same moment within
 * [MAX_AIR_SKEW_MS]: the streaming-vs-linear gap is a couple of days, while a one-episode
 * numbering shift on a weekly show is a full week and is rejected. With no TMDB date there is
 * nothing to cross-check against, so a TVmaze-only value is never lent.
 */
internal fun reconcileAirDate(
    tmdbDate: String?,
    maze: TvMazeEpisodeDto?,
    zone: ZoneId = ZoneId.systemDefault(),
): AirDateChoice {
    val stampMs = maze?.airstamp?.let { AirTimeFormatter.parseAirdate(it, zone) }
    val tmdbMs = tmdbDate?.let { AirTimeFormatter.parseAirdate(it, zone) }
    val trusted = tmdbDate != null && maze != null && stampMs != null && tmdbMs != null &&
        abs(stampMs - tmdbMs) <= MAX_AIR_SKEW_MS
    return if (trusted) {
        AirDateChoice(
            displayDate = maze?.airdate?.takeIf { it.isNotBlank() } ?: tmdbDate,
            schedulingDate = maze?.airstamp?.takeIf { it.isNotBlank() } ?: tmdbDate,
        )
    } else {
        AirDateChoice(tmdbDate, tmdbDate)
    }
}

/**
 * How far apart the streaming drop and the linear listing may honestly be (a Friday drop against
 * a Sunday linear date is two days; the 20:00-local pin on the TMDB side widens it a little
 * more), while a one-episode numbering shift on a weekly show is a full week out and rejected.
 */
const val MAX_AIR_SKEW_MS = 4L * 24 * 60 * 60 * 1000
