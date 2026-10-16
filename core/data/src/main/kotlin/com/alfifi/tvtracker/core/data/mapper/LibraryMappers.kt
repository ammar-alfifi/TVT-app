package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.RatingSource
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
    imdbRating = imdbRating,
    ratingSource = RatingSource.fromRaw(ratingSource),
)

/** `custom_list_items` → ordered list row. */
internal fun CustomListItemEntity.toListItem(): ListItem = ListItem(
    itemKey = itemKey,
    itemType = ListItemType.fromRaw(itemType) ?: ListItemType.MOVIE,
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = runCatching { ListImageKind.valueOf(imageKind) }.getOrDefault(ListImageKind.POSTER),
    personalRating = personalRating,
    customImagePath = customImagePath,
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
    fields = ListField.parse(fieldsConfig),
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
