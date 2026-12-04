package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import javax.inject.Inject
import javax.inject.Singleton

/** The watch-log contract the detectors need; no detector writes to the log. */
interface WatchedEpisodeSource {
    suspend fun codes(showId: Long): Set<String>
}

@Singleton
class RoomWatchedEpisodeSource @Inject constructor(
    private val episodes: EpisodeDao,
) : WatchedEpisodeSource {
    override suspend fun codes(showId: Long): Set<String> =
        episodes.watchedFor(showId).mapTo(mutableSetOf()) { "S${it.season}E${it.episode}" }
}
