package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.NotificationInboxEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.EpisodeRef
import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationDraft
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse

internal fun NotificationInboxEntity.toDomain(): InboxNotification = InboxNotification(
    id = id,
    eventKey = eventKey,
    kind = NotificationKind.fromRaw(kind),
    title = title,
    body = body,
    mediaId = mediaId,
    mediaType = mediaType,
    posterPath = posterPath,
    priority = NotificationPriority.fromRaw(priority),
    createdAt = createdAt,
    readAt = readAt,
    snoozedUntil = snoozedUntil,
    deliveredAt = deliveredAt,
    episode = seasonNumber?.let { season ->
        episodeNumber?.let { number ->
            EpisodeRef(
                id = episodeId ?: 0,
                title = episodeTitle,
                season = season,
                number = number,
                seasonTotal = seasonTotal,
            )
        }
    },
)

internal fun NotificationDraft.toEntity(now: Long): NotificationInboxEntity = NotificationInboxEntity(
    eventKey = eventKey,
    kind = kind.raw,
    title = title,
    body = body,
    mediaId = mediaId,
    mediaType = mediaType,
    posterPath = posterPath,
    priority = priority.raw,
    createdAt = now,
    episodeId = episode?.id,
    episodeTitle = episode?.title,
    seasonNumber = episode?.season,
    episodeNumber = episode?.number,
    seasonTotal = episode?.seasonTotal,
)

internal fun NotificationSubscriptionEntity.toDomain(): NotificationSubscription =
    NotificationSubscription(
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

internal fun NotificationSubscription.toEntity(
    existing: NotificationSubscriptionEntity?,
): NotificationSubscriptionEntity = NotificationSubscriptionEntity(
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

internal fun MediaSummary.toSubscriptionEntity(now: Long): NotificationSubscriptionEntity =
    NotificationSubscriptionEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        createdAt = now,
        primed = false,
    )

internal fun TmdbShowResponse.toShowSnapshot(): ShowSnapshot = ShowSnapshot(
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

private fun TmdbEpisodeToAirDto.toSnapshot(): EpisodeSnapshot = EpisodeSnapshot(
    id = id,
    title = name,
    season = seasonNumber,
    number = episodeNumber,
    airDate = airDate,
)
