package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.api.TmdbApi
import javax.inject.Inject
import javax.inject.Singleton

/** The network boundary: detectors see source snapshots, never HTTP payloads or request shapes. */
interface ShowSnapshotSource {
    suspend fun show(mediaId: Long): ShowSnapshot

    suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot>
}

@Singleton
class TmdbShowSnapshotSource @Inject constructor(
    private val api: TmdbApi,
    private val numbering: SeasonNumberingResolver,
) : ShowSnapshotSource {
    override suspend fun show(mediaId: Long): ShowSnapshot = api.show(mediaId).toSnapshot()

    /**
     * The season's episodes as the app numbers them, not as TMDB lists them.
     *
     * The detector's whole job is deciding «is S2E5 new?», so it must read the same spine the
     * details screen and the counters read; a raw TMDB listing numbers a split episode
     * differently. Metadata (title, air date) comes from the spine's attached listing; a spine
     * number the listing does not know stays in the answer with no id and no air date, because it
     * is still an episode the store counts.
     */
    override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> {
        val spine = numbering.season(mediaId, EventTarget.TV, season)
        return spine.numbers.map { number ->
            val meta = spine.metadata[number]
            EpisodeSnapshot(
                // The id is TMDB metadata, never the identity: 0 means «the listing has none».
                id = meta?.episodeId ?: 0L,
                title = meta?.name,
                season = season,
                number = number,
                airDate = meta?.airDate,
            )
        }
    }
}
