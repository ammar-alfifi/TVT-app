package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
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

/** The network boundary: detectors see source snapshots, never HTTP payloads or request shapes. */
interface ShowSnapshotSource {
    suspend fun show(mediaId: Long): ShowSnapshot

    suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot>
}

/**
 * The season's episodes as the app numbers them, with the most precise air moment each source can
 * honestly lend.
 *
 * The spine (from [SeasonNumberingResolver]) decides *which* numbers exist and in which space;
 * the sources only lend dates to numbers they also carry. TMDB's `air_date` is a bare calendar
 * date — no time, no zone — and for a show that streams before it airs linearly it records the
 * linear date (a Friday streaming drop listed under Sunday), so pinning it to 20:00 local (see
 * [AirTimeFormatter]) announced the episode days after it was already watchable. TVmaze carries
 * the actual air instant with its offset for the same episode, so where the two agree to within
 * [MAX_AIR_SKEW_MS] the precise instant wins and the date-only value is only the fallback (and
 * the cross-check that proves TVmaze is talking about the same episode: a numbering shift of one
 * weekly episode is seven days out and is never lent).
 */
@Singleton
class NetworkShowSnapshotSource @Inject constructor(
    private val api: TmdbApi,
    private val tvMazeApi: TvMazeApi,
    private val numbering: SeasonNumberingResolver,
    private val ratingsRepository: RatingsRepository,
    private val clock: Clock,
) : ShowSnapshotSource {
    private val stampsMutex = Mutex()
    private val stampsCache = mutableMapOf<Long, CachedStamps>()

    override suspend fun show(mediaId: Long): ShowSnapshot = api.show(mediaId).toSnapshot()

    /**
     * Metadata (title, air date) comes from the spine's attached listing; a spine number the
     * listing does not know stays in the answer with no id and no air date, because it is still
     * an episode the store counts.
     */
    override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> {
        val spine = numbering.season(mediaId, EventTarget.TV, season)
        // An UNVERIFIED seal attaches no metadata at all, so every airDate would read null
        // and the detector would stay silent about this show forever (then announce a
        // backlog the day it anchors). Fall back to TMDB's own listing for the missing
        // dates/titles — the spine still decides *which* numbers exist and in which
        // space; the listing only lends its dates to numbers it also carries.
        val listingByNumber = if (spine.numbers.any { spine.metadata[it]?.airDate == null }) {
            runCatchingCancellable {
                api.season(id = mediaId, season = season, language = TmdbLanguage.title)
                    .toDomain().episodes
            }.getOrNull().orEmpty().associateBy { it.episodeNumber }
        } else {
            emptyMap()
        }
        val metas = spine.numbers.map { number -> spine.metadata[number] ?: listingByNumber[number] }
        // The precise instant is only ever lent against a TMDB date it can be cross-checked
        // with, so a season with no TMDB dates at all (and no listing) costs no TVmaze reads.
        val stamps = if (metas.any { it?.airDate != null }) preciseAirStamps(mediaId) else emptyMap()
        return spine.numbers.mapIndexed { index, number ->
            EpisodeSnapshot(
                // The id is TMDB metadata, never the identity: 0 means «the listing has none».
                id = metas[index]?.episodeId ?: 0L,
                title = metas[index]?.name,
                season = season,
                number = number,
                airDate = preciseAirDate(stamps[season to number], metas[index]?.airDate, clock.zone),
            )
        }
    }

    /**
     * TVmaze's air instants for one show, memoized for [STAMPS_CACHE_TTL_MS]: a scan reads the
     * newest two seasons back to back, and the second read must not pay for the same show again.
     * Every failure answers empty — the TMDB date then stands exactly as it did without TVmaze.
     */
    private suspend fun preciseAirStamps(mediaId: Long): Map<Pair<Int, Int>, String> {
        val cached = stampsMutex.withLock {
            stampsCache[mediaId]?.takeIf { clock.millis() - it.fetchedAt < STAMPS_CACHE_TTL_MS }?.stamps
        }
        if (cached != null) return cached
        val stamps = fetchPreciseAirStamps(mediaId)
        stampsMutex.withLock {
            if (stampsCache.size >= MAX_CACHED_SHOWS) stampsCache.remove(stampsCache.keys.first())
            stampsCache[mediaId] = CachedStamps(stamps, clock.millis())
        }
        return stamps
    }

    private suspend fun fetchPreciseAirStamps(mediaId: Long): Map<Pair<Int, Int>, String> {
        val imdbId = ratingsRepository.imdbIdFor(EventTarget.TV, mediaId)?.takeIf { it.isNotBlank() }
            ?: runCatchingCancellable { api.show(mediaId).externalIds?.imdbId }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        val show = imdbId?.let { id -> runCatchingCancellable { tvMazeApi.lookupShow(id) }.getOrNull() }
        val episodes = show?.let { runCatchingCancellable { tvMazeApi.episodes(it.id) }.getOrDefault(emptyList()) }
        return episodes?.airStampsByEpisode() ?: emptyMap()
    }

    private data class CachedStamps(
        val stamps: Map<Pair<Int, Int>, String>,
        val fetchedAt: Long,
    )

    private companion object {
        /** Long enough to cover one scan's season reads, short enough to re-ask next scan. */
        const val STAMPS_CACHE_TTL_MS = 10 * 60 * 1000L
        const val MAX_CACHED_SHOWS = 16
    }
}

/** Air instants by `(season, episode)`; specials (season 0, or no number) never lend a date. */
internal fun List<TvMazeEpisodeDto>.airStampsByEpisode(): Map<Pair<Int, Int>, String> =
    mapNotNull { episode ->
        val season = episode.season?.takeIf { it >= 1 } ?: return@mapNotNull null
        val number = episode.number ?: return@mapNotNull null
        val stamp = episode.airstamp?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        (season to number) to stamp
    }.toMap()

/**
 * The air date to hand the detector: TVmaze's precise instant when it corroborates TMDB's date,
 * otherwise TMDB's date unchanged. A stamp with no TMDB date to check against is never lent —
 * without the cross-check there is no proof both sources number the same episode alike.
 */
internal fun preciseAirDate(stamp: String?, tmdbAirDate: String?, zone: ZoneId): String? {
    val stampMs = stamp?.let { AirTimeFormatter.parseAirdate(it, zone) }
    val tmdbMs = tmdbAirDate?.let { AirTimeFormatter.parseAirdate(it, zone) }
    val corroborated = stamp != null && stampMs != null && tmdbMs != null &&
        abs(stampMs - tmdbMs) <= MAX_AIR_SKEW_MS
    return if (corroborated) stamp else tmdbAirDate
}

/**
 * How far apart the streaming drop and the linear listing may honestly be (a Friday drop against
 * a Sunday linear date is two days; the 20:00-local pin on the TMDB side widens it a little
 * more), while a one-episode numbering shift on a weekly show is a full week out and rejected.
 */
const val MAX_AIR_SKEW_MS = 4L * 24 * 60 * 60 * 1000
