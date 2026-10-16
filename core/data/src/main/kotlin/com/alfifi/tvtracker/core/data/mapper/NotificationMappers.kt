package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.NotificationHistoryEntity
import com.alfifi.tvtracker.core.database.entity.SubscriptionEntity
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.DiscoverSnapshot
import com.alfifi.tvtracker.core.domain.model.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.core.domain.model.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.model.ShowSnapshot
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse

internal fun NotificationHistoryEntity.toAppNotification(): AppNotification = AppNotification(
    id = id,
    dedupKey = dedupKey,
    type = NotificationType.fromRaw(type) ?: NotificationType.UNKNOWN,
    title = title,
    body = body,
    mediaId = mediaId,
    mediaType = mediaType,
    posterPath = posterPath,
    priority = priorityOf(priority),
    receivedAt = receivedAt,
    isRead = isRead,
    snoozedUntil = snoozedUntil,
)

internal fun NotificationCandidate.toEntity(receivedAt: Long): NotificationHistoryEntity =
    NotificationHistoryEntity(
        dedupKey = dedupKey,
        type = type.raw,
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        body = body,
        posterPath = posterPath,
        priority = priority.raw,
        receivedAt = receivedAt,
    )

internal fun SubscriptionEntity.toDomain(): NotificationSubscription = NotificationSubscription(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    lastKnownSeason = lastKnownSeason,
    lastKnownEpisode = lastKnownEpisode,
    lastAnnouncedSeason = lastAnnouncedSeason,
    notifyNewSeason = notifyNewSeason,
    notifyNewEpisodes = notifyNewEpisodes,
    createdAt = createdAt,
)

/** Writes the checker's updated state back, keeping the original [existing] `createdAt`. */
internal fun NotificationSubscription.toEntity(existing: SubscriptionEntity?): SubscriptionEntity =
    SubscriptionEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        lastKnownSeason = lastKnownSeason,
        lastKnownEpisode = lastKnownEpisode,
        lastAnnouncedSeason = lastAnnouncedSeason,
        notifyNewSeason = notifyNewSeason,
        notifyNewEpisodes = notifyNewEpisodes,
        createdAt = existing?.createdAt ?: createdAt,
    )

/**
 * A new subscription starts **un-primed** (`lastKnownEpisode` null), so the first check only
 * establishes a baseline instead of announcing the episode that already aired. The web seeds
 * `S1E1` here, which makes the very first check report the current last episode as new.
 */
internal fun MediaSummary.toSubscriptionEntity(now: Long, seasonCount: Int?): SubscriptionEntity =
    SubscriptionEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        lastKnownSeason = seasonCount,
        lastKnownEpisode = null,
        lastAnnouncedSeason = seasonCount,
        notifyNewSeason = true,
        notifyNewEpisodes = true,
        createdAt = now,
    )

internal fun TmdbShowResponse.toSnapshot(): ShowSnapshot = ShowSnapshot(
    title = name.orEmpty(),
    posterPath = posterPath,
    numberOfSeasons = numberOfSeasons,
    status = status,
    seasons = seasons.map {
        SeasonSnapshot(
            seasonNumber = it.seasonNumber,
            airDate = it.airDate,
            episodeCount = it.episodeCount,
        )
    },
    lastEpisode = lastEpisodeToAir?.toSnapshot(),
    nextEpisode = nextEpisodeToAir?.toSnapshot(),
)

internal fun TmdbMediaDto.toDiscoverSnapshot(fallbackType: String): DiscoverSnapshot =
    DiscoverSnapshot(
        mediaId = id,
        mediaType = mediaType?.takeIf { it == MOVIE || it == TV } ?: fallbackType,
        title = title ?: name.orEmpty(),
        posterPath = posterPath,
        popularity = popularity ?: 0.0,
        voteCount = voteCount ?: 0,
        releaseDate = releaseDate ?: firstAirDate,
    )

private fun TmdbEpisodeToAirDto.toSnapshot(): EpisodeSnapshot =
    EpisodeSnapshot(season = seasonNumber, number = episodeNumber, airDate = airDate)

private fun priorityOf(raw: String): NotificationPriority =
    NotificationPriority.entries.firstOrNull { it.raw == raw } ?: NotificationPriority.NORMAL

private const val MOVIE = "movie"
private const val TV = "tv"
