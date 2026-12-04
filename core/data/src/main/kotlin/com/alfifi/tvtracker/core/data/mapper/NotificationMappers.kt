package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse

internal fun NotificationFollowEntity.toDomain(): FollowedTitle = FollowedTitle(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    createdAt = createdAt,
    notifyEpisodes = notifyEpisodes,
    notifyPremieres = notifyPremieres,
    notifyUpcoming = notifyUpcoming,
    primed = primed,
    lastSeenSeason = lastSeenSeason,
    lastSeenEpisode = lastSeenEpisode,
    nextAirAt = nextAirAt,
)

internal fun FollowedTitle.toEntity(existing: NotificationFollowEntity?): NotificationFollowEntity =
    NotificationFollowEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        createdAt = existing?.createdAt ?: createdAt,
        notifyEpisodes = notifyEpisodes,
        notifyPremieres = notifyPremieres,
        notifyUpcoming = notifyUpcoming,
        primed = primed,
        lastSeenSeason = lastSeenSeason,
        lastSeenEpisode = lastSeenEpisode,
        nextAirAt = nextAirAt,
    )

internal fun MediaSummary.toFollowEntity(now: Long): NotificationFollowEntity =
    NotificationFollowEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        createdAt = now,
        primed = false,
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

internal fun TmdbEpisodeDto.toSnapshot(): EpisodeSnapshot = EpisodeSnapshot(
    id = id,
    title = name,
    season = seasonNumber,
    number = episodeNumber,
    airDate = airDate,
)

internal fun EpisodeEntity.toSnapshot(): EpisodeSnapshot = EpisodeSnapshot(
    id = episodeId,
    title = title,
    season = season,
    number = episode,
    airDate = null,
)
