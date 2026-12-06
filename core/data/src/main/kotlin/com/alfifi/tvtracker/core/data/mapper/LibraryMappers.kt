package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.core.network.TmdbLanguage

/** `user_media` → library card row. */
internal fun UserMediaEntity.toLibraryEntry(): LibraryEntry = LibraryEntry(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title.webTitleOrEmpty(),
    posterPath = posterPath,
    backdropPath = backdropPath,
    userRating = userRating,
    review = review,
    isLiked = isLiked,
    isInWatchlist = isInWatchlist,
    isWatched = isWatched,
    watchedAt = watchedAt,
    updatedAt = updatedAt,
    createdAt = createdAt,
    ratedAt = ratedAt,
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
    addedAt = addedAt,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedDate,
    reviewed = reviewed,
    secondaryImagePath = secondaryImagePath,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
    meta = ListMetaCodec.decode(metaJson),
)

/**
 * A list row → the table again, used when an undo puts a removed item back.
 *
 * The personal state, both images and the captured metadata all travel with the row, so an undone
 * deletion restores the item exactly as it was — not a stripped copy of it.
 */
internal fun ListItem.toListItemEntity(listId: Long): CustomListItemEntity = CustomListItemEntity(
    listId = listId,
    itemKey = itemKey,
    itemType = itemType.raw,
    position = position,
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = imageKind.name,
    personalRating = personalRating,
    customImagePath = customImagePath,
    addedAt = addedAt,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedDate,
    reviewed = reviewed,
    secondaryImagePath = secondaryImagePath,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
    metaJson = ListMetaCodec.encode(meta),
    titleLang = TmdbLanguage.title,
)

/** `custom_lists` + count + its definition → list card. */
internal fun CustomListSummary.toCustomList(
    kind: CustomListKind? = null,
): CustomList = CustomList(
    id = id,
    name = name,
    description = description,
    coverUrl = coverUrl,
    itemCount = itemCount,
    createdAt = createdAt,
    sortOrder = sortOrder,
    fields = ListFieldsCodec.parse(fieldsConfig),
    folderId = folderId,
    viewMode = ListViewMode.fromRaw(viewMode),
    contentType = contentType,
    coverMode = ListCoverMode.fromRaw(coverMode),
    coverItemKey = coverItemKey,
    sourceId = sourceId,
    updatedAt = updatedAt,
    coverImagePath = coverImagePath,
    sortMode = ListSortMode.fromRaw(sortMode),
    typeFilter = ListTypeFilter.fromRaw(typeFilter),
    // A pinned cover only counts while the list is set to use it; the query resolves the poster
    // either way, and the mode is what decides whether it is drawn.
    coverItemPath = coverItemPath.takeIf { coverMode == ListCoverMode.ITEM.raw },
    kind = kind ?: CustomListKind.Manual,
)

/**
 * A smart list's query row → the same `ListItem` shape every list row has (ع1, §3-ب).
 *
 * Position is the query's own order, so the screen keeps one renderer. Every personal field comes
 * from the same priority the plan uses — this list's own row first, then the library/episode record
 * — so what the card draws is what its rules matched.
 */
internal fun SmartListItemRow.toListItem(position: Int): ListItem {
    // An episode's identity is (show, season, number); a `tv:showId` key would open the series and
    // silently lose which episode the row meant. Works keep their ordinary library key.
    val episodeRef = season?.let { s -> episode?.let { e -> ListItemRef.Episode(mediaId, s, e) } }
    return ListItem(
        itemKey = episodeRef?.itemKey ?: libraryKey(mediaType, mediaId),
        itemType = episodeRef?.itemType ?: (ListItemType.fromRaw(mediaType) ?: ListItemType.MOVIE),
        // Blank, not invented: the row renderer falls back to its own localized wording.
        title = title.orEmpty(),
        subtitle = null,
        workTitle = episodeRef?.let { showTitle },
        imagePath = posterPath,
        imageKind = if (episodeRef != null) ListImageKind.STILL else ListImageKind.POSTER,
        personalRating = userRating,
        customImagePath = customImagePath,
        position = position,
        addedAt = addedAt,
        isLiked = isLiked,
        review = review,
        watchedDate = watchedDate,
        ratedAt = ratedAt,
        // The row's own flag, exactly as stored: a note that comes from the library record is the
        // library's, and writing this row back must not turn it into a list-level flag.
        reviewed = reviewed,
        secondaryImagePath = secondaryImagePath,
        customImageSource = customImageSource,
        secondaryImageSource = secondaryImageSource,
        meta = ListMeta(
            // The local store has no per-episode IMDb score; the show's score would be a lie here.
            rating = if (episodeRef != null) null else imdbRating,
            votes = if (episodeRef != null) null else imdbVotes,
            year = releaseDate?.take(4)?.toIntOrNull(),
            runtimeMinutes = runtimeMinutes,
            genreIds = parseGenreIds(genreIds),
            overview = overview,
            stillPath = backdropPath,
            isAdult = isAdult,
        ),
    )
}

/** `"28,35"` → `[28, 35]`; an unknown or unparsable entry is dropped rather than guessed. */
internal fun parseGenreIds(raw: String?): List<Int> = raw.orEmpty()
    .split(',')
    .mapNotNull { it.trim().toIntOrNull() }
    .filter { it > 0 }
    .distinct()

/** `list_folders` → hub node data. */
internal fun ListFolderEntity.toListFolder(): ListFolder = ListFolder(
    id = id,
    name = name,
    parentId = parentId,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sourceId = sourceId,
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
    stillPath = stillPath,
)

/**
 * `episodes` → one row of the ratings hub, with the show it belongs to.
 *
 * [show] can be absent when an episode is the only row the user ever wrote (the show was never
 * added to the library); the row keeps the episode's own title and still, and the screen falls back
 * to a neutral «مسلسل» label instead of hiding a rating the user made.
 */
internal fun EpisodeEntity.toRatedEpisode(show: UserMediaEntity?): RatedEpisode = RatedEpisode(
    episodeId = episodeId,
    showId = showId,
    mediaType = mediaType,
    showTitle = show?.title.webTitleOrEmpty(),
    posterPath = show?.posterPath,
    backdropPath = show?.backdropPath,
    season = season,
    episode = episode,
    episodeTitle = title,
    stillPath = stillPath,
    rating = userRating,
    isLiked = isLiked,
    review = review,
    ratedAt = ratedAt,
    watchedAt = watchedAt,
)

/**
 * A web key («tv:60059», «movie:475557») is the placeholder an import writes before the real name
 * is known. A card must never draw it as a title: an empty line beside the artwork is honest,
 * «tv:60059» looks like a broken library.
 */
internal fun String?.webTitleOrEmpty(): String =
    orEmpty().takeUnless { WEB_KEY.matches(it) }.orEmpty()

internal val WEB_KEY = Regex("^(tv|movie):\\d{1,12}$")
