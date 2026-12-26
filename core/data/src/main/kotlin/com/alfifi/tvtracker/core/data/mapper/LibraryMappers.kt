@file:Suppress("TooManyFunctions") // one mapper per row source; merging them would couple the sources

package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.SmartItemSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.SmartListResultEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.format.foldForSearch
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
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
    originCountries = originCountries?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
    originalLanguage = originalLanguage,
    genreIds = genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.distinct().orEmpty(),
)

/** `custom_list_items` → ordered list row. */
internal fun CustomListItemEntity.toListItem(): ListItem = listItemOf(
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
    ratedAt = ratedAt,
    reviewed = reviewed,
    secondaryImagePath = secondaryImagePath,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
    meta = ListMetaCodec.decode(metaJson),
)

/**
 * `smart_list_results` → the same row shape.
 *
 * One constructor for both tables (see [listItemOf]): a smart list's row and a manual list's row
 * are the same data, so the screen and its renderer cannot grow a second dialect of it.
 */
internal fun SmartListResultEntity.toListItem(): ListItem = listItemOf(
    itemKey = targetKey,
    itemType = ListItemType.fromRaw(itemType) ?: ListItemType.MOVIE,
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = runCatching { ListImageKind.valueOf(imageKind) }.getOrDefault(ListImageKind.POSTER),
    personalRating = personalRating,
    customImagePath = customImagePath,
    position = sortRank,
    addedAt = addedAt,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedDate,
    ratedAt = ratedAt,
    reviewed = reviewed,
    secondaryImagePath = secondaryImagePath,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
    meta = ListMetaCodec.decode(metaJson),
)

/**
 * The one list-row constructor.
 *
 * Both stored rows and materialised rows carry exactly these fields, so they share this list of
 * named arguments instead of two parallel constructors that drift apart.
 */
@Suppress("LongParameterList") // the list row's own fields; a wrapper would only rename them.
private fun listItemOf(
    itemKey: String,
    itemType: ListItemType,
    title: String,
    subtitle: String?,
    workTitle: String?,
    imagePath: String?,
    imageKind: ListImageKind,
    personalRating: Double?,
    customImagePath: String?,
    position: Int,
    addedAt: Long,
    isLiked: Boolean,
    review: String?,
    watchedDate: Long?,
    ratedAt: Long?,
    reviewed: Boolean,
    secondaryImagePath: String?,
    customImageSource: String?,
    secondaryImageSource: String?,
    meta: ListMeta?,
): ListItem = ListItem(
    itemKey = itemKey,
    itemType = itemType,
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = imageKind,
    personalRating = personalRating,
    customImagePath = customImagePath,
    position = position,
    addedAt = addedAt,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedDate,
    ratedAt = ratedAt,
    reviewed = reviewed,
    secondaryImagePath = secondaryImagePath,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
    meta = meta,
)

/**
 * The materialised row as the screen draws it, with the shared snapshot filling its gaps.
 *
 * The snapshot is a **filler** (D-H): a title the row already has, an image it already carries, a
 * score or a synopsis the device already knows, all stay. It only answers what the row is silent
 * about — the episode's public score, its runtime, the network, the synopsis.
 */
internal fun SmartListResultEntity.toListItem(
    snapshot: SmartItemSnapshotEntity?,
): ListItem {
    val row = toListItem()
    if (snapshot == null) return row
    return row.copy(
        title = row.title.ifBlank { snapshot.title.orEmpty() },
        imagePath = row.imagePath ?: snapshot.imagePath,
        meta = mergeMeta(row.meta, ListMetaCodec.decode(snapshot.metaJson)),
    )
}

private fun ListMeta.originFrom(filler: ListMeta): Pair<List<String>, String?> =
    originCountries.ifEmpty { filler.originCountries } to
        (originalLanguage ?: filler.originalLanguage)

/** Each missing chip is filled from [filler]; nothing the row already states is replaced. */
internal fun mergeMeta(meta: ListMeta?, filler: ListMeta?): ListMeta? {
    if (filler == null) return meta
    val base = meta ?: ListMeta()
    val (mergedCountries, mergedLanguage) = base.originFrom(filler)
    return base.copy(
        rating = base.rating ?: filler.rating,
        votes = base.votes ?: filler.votes,
        year = base.year ?: filler.year,
        runtimeMinutes = base.runtimeMinutes ?: filler.runtimeMinutes,
        network = base.network ?: filler.network,
        episodeCount = base.episodeCount ?: filler.episodeCount,
        seasonCount = base.seasonCount ?: filler.seasonCount,
        genres = base.genres.ifEmpty { filler.genres },
        genreIds = base.genreIds.ifEmpty { filler.genreIds },
        overview = base.overview ?: filler.overview,
        stillPath = base.stillPath ?: filler.stillPath,
        isAdult = base.isAdult || filler.isAdult,
        ageRating = base.ageRating ?: filler.ageRating,
        originCountries = mergedCountries,
        originalLanguage = mergedLanguage,
    )
}

/** The resolver's snapshot → the shared table's row. */
internal fun ListItemSnapshot.toSnapshotEntity(
    targetKey: String,
    fetchedAt: Long,
): SmartItemSnapshotEntity = SmartItemSnapshotEntity(
    targetKey = targetKey,
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = imageKind.name,
    metaJson = ListMetaCodec.encode(meta),
    titleLang = TmdbLanguage.title,
    fetchedAt = fetchedAt,
)

/**
 * The plan's row → the derived table's row: the one conversion the refresh performs.
 *
 * The `ListItem` is built first, so the materialised row cannot encode anything the live plan would
 * not have drawn — and its `metaJson` uses the same codec as a manual row.
 */
internal fun SmartListItemRow.toResultEntity(listId: Long, rank: Int): SmartListResultEntity {
    val item = toListItem(rank)
    return SmartListResultEntity(
        listId = listId,
        targetKey = item.itemKey,
        itemType = item.itemType.raw,
        sortRank = rank,
        // A row whose title is unknown stays blank and the screen says so in its own words; a key
        // is not a title, and an imported row that never learned one used to paint «tv:60574».
        title = item.title.takeUnless { it == item.itemKey }.orEmpty(),
        subtitle = item.subtitle,
        workTitle = item.workTitle,
        imagePath = item.imagePath,
        imageKind = item.imageKind.name,
        personalRating = item.personalRating,
        customImagePath = item.customImagePath,
        addedAt = item.addedAt,
        isLiked = item.isLiked,
        review = item.review,
        watchedDate = item.watchedDate,
        ratedAt = item.ratedAt,
        reviewed = item.reviewed,
        secondaryImagePath = item.secondaryImagePath,
        customImageSource = item.customImageSource,
        secondaryImageSource = item.secondaryImageSource,
        metaJson = ListMetaCodec.encode(item.meta),
        // The search index is built here, once per refresh, from what the row actually shows.
        searchText = listOfNotNull(item.title.takeUnless { it == item.itemKey }, item.workTitle, item.subtitle)
            .filter(String::isNotBlank)
            .joinToString(" ")
            .takeIf(String::isNotBlank)
            ?.foldForSearch(),
    )
}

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
    ratedAt = ratedAt,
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
@Suppress("CyclomaticComplexMethod")
internal fun SmartListItemRow.toListItem(position: Int): ListItem {
    val explicitKey = itemKey?.takeIf { it.isNotBlank() }
    // An episode's identity is (show, season, number); a `tv:showId` key would open the series and
    // silently lose which episode the row meant. Works keep their ordinary library key.
    val episodeRef = if (explicitKey == null) {
        season?.let { s -> episode?.let { e -> ListItemRef.Episode(mediaId, s, e) } }
    } else {
        null
    }
    return ListItem(
        itemKey = explicitKey ?: episodeRef?.itemKey ?: libraryKey(mediaType, mediaId),
        itemType = if (explicitKey != null) {
            ListItemType.fromRaw(mediaType) ?: ListItemType.MOVIE
        } else {
            episodeRef?.itemType ?: (ListItemType.fromRaw(mediaType) ?: ListItemType.MOVIE)
        },
        // Blank, not invented: the row renderer falls back to its own localized wording.
        title = title.orEmpty(),
        subtitle = subtitle,
        workTitle = when {
            explicitKey != null -> showTitle
            episodeRef != null -> showTitle
            else -> null
        },
        imagePath = posterPath,
        imageKind = when {
            explicitKey != null -> imageKind?.let { raw ->
                runCatching { ListImageKind.valueOf(raw) }.getOrDefault(ListImageKind.POSTER)
            } ?: ListImageKind.POSTER
            episodeRef != null -> ListImageKind.STILL
            else -> ListImageKind.POSTER
        },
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
        meta = if (explicitKey != null) {
            ListMetaCodec.decode(metaJson)
        } else {
            ListMeta(
                // An episode's own IMDb score (from its cached episode rating), never the show's.
                rating = imdbRating,
                votes = if (episodeRef != null) null else imdbVotes,
                year = releaseDate?.take(4)?.toIntOrNull(),
                runtimeMinutes = runtimeMinutes,
                genreIds = parseGenreIds(genreIds),
                overview = overview,
                stillPath = backdropPath,
                isAdult = isAdult,
                originCountries = originCountries?.split(',')
                    ?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
                originalLanguage = originalLanguage,
            )
        },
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
internal fun EpisodeEntity.toRatedEpisode(show: LibraryShowRow?): RatedEpisode = RatedEpisode(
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
    showGenreIds = show?.genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList(),
    showOriginCountries = show?.originCountries?.split(',')
        ?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
    showOriginalLanguage = show?.originalLanguage,
)

/**
 * A web key («tv:60059», «movie:475557») is the placeholder an import writes before the real name
 * is known. A card must never draw it as a title: an empty line beside the artwork is honest,
 * «tv:60059» looks like a broken library.
 */
internal fun String?.webTitleOrEmpty(): String =
    orEmpty().takeUnless { WEB_KEY.matches(it) }.orEmpty()

internal val WEB_KEY = Regex("^(tv|movie):\\d{1,12}$")
