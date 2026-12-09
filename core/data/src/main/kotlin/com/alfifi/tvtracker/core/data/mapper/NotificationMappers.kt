package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.WatchedFollowRow
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse

/**
 * A watched title becomes a follow by derivation, not by a stored row anyone toggled: the
 * scan reads the watch log, so this maps that row and nothing more.
 */
internal fun WatchedFollowRow.toDomain(): FollowedTitle = FollowedTitle(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    createdAt = createdAt,
)

internal fun TmdbShowResponse.toSnapshot(): ShowSnapshot = ShowSnapshot(
    title = name.orEmpty(),
    posterPath = posterPath,
    seasonCount = numberOfSeasons,
    seasons = seasons.map { season ->
        SeasonSnapshot(
            number = season.seasonNumber,
            airDate = season.airDate,
            episodeCount = season.episodeCount,
        )
    },
    lastAired = lastEpisodeToAir?.toSnapshot(),
    next = nextEpisodeToAir?.toSnapshot(),
)

internal fun TmdbEpisodeToAirDto.toSnapshot(): EpisodeSnapshot = EpisodeSnapshot(
    id = id,
    title = name,
    season = seasonNumber,
    number = episodeNumber,
    airDate = airDate,
)
