package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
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
) : ShowSnapshotSource {
    override suspend fun show(mediaId: Long): ShowSnapshot = api.show(mediaId).toSnapshot()

    override suspend fun episodes(mediaId: Long, season: Int): List<EpisodeSnapshot> =
        api.season(mediaId, season).episodes.map { it.toSnapshot() }
}
