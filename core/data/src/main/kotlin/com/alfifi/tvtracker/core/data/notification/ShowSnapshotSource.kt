package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.data.resolver.reconcileAirDate
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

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
 * linear date (a Friday streaming drop listed under Sunday), so pinning it to 20:00 local announced
 * the episode days after it was already watchable. The shared [EpisodeAirDateResolver] lends
 * TVmaze's actual air instant when it corroborates TMDB's date; otherwise the TMDB value stands.
 */
@Singleton
class NetworkShowSnapshotSource @Inject constructor(
    private val api: TmdbApi,
    private val numbering: SeasonNumberingResolver,
    private val airDates: EpisodeAirDateSource,
) : ShowSnapshotSource {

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
        val airInfo = if (metas.any { it?.airDate != null }) airDates.airInfo(mediaId) else emptyMap()
        val zone = ZoneId.systemDefault()
        return spine.numbers.mapIndexed { index, number ->
            val meta = metas[index]
            val tmdbDate = meta?.airDate
            val maze = airInfo[season to number]
            val choice = reconcileAirDate(tmdbDate, maze, zone)
            EpisodeSnapshot(
                // The id is TMDB metadata, never the identity: 0 means «the listing has none».
                id = meta?.episodeId ?: 0L,
                title = meta?.name,
                season = season,
                number = number,
                airDate = choice.schedulingDate,
            )
        }
    }
}
