package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode

/** `user_media` → library card row. */
internal fun UserMediaEntity.toLibraryEntry(): LibraryEntry = LibraryEntry(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    userRating = userRating,
    review = review,
    isLiked = isLiked,
    isInWatchlist = isInWatchlist,
    isWatched = isWatched,
    watchedAt = watchedAt,
    updatedAt = updatedAt,
)

/** `custom_list_items` → ordered list row. */
internal fun CustomListItemEntity.toLibraryItem(): LibraryItem = LibraryItem(
    mediaId = mediaId,
    mediaType = mediaType,
    title = titleSnapshot,
    posterPath = posterSnapshot,
    position = position,
)

/** `custom_lists` + count → list card. */
internal fun CustomListSummary.toCustomList(): CustomList = CustomList(
    id = id,
    name = name,
    description = description,
    coverUrl = coverUrl,
    itemCount = itemCount,
    createdAt = createdAt,
    sortOrder = sortOrder,
)

/** `episodes` → history log row. */
internal fun EpisodeEntity.toWatchedEpisode(): WatchedEpisode = WatchedEpisode(
    episodeId = episodeId,
    showId = showId,
    mediaType = mediaType,
    season = season,
    episode = episode,
    title = title,
    watchedAt = watchedAt,
    userRating = userRating,
)
