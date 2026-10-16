package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.network.model.TmdbGenreDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbProviderDto

private const val FALLBACK_TITLE = "—"

/** Best-effort localized title across movie, series and person shapes. */
internal val TmdbMediaDto.displayTitle: String
    get() = title ?: name ?: originalTitle ?: originalName ?: FALLBACK_TITLE

/**
 * Maps a TMDB list item to the domain summary. [fallbackMediaType] is used for discover/trending
 * payloads that omit `media_type`.
 */
fun TmdbMediaDto.toSummary(fallbackMediaType: String? = null): MediaSummary = MediaSummary(
    mediaId = id,
    mediaType = mediaType ?: fallbackMediaType ?: "movie",
    title = displayTitle,
    originalTitle = originalTitle ?: originalName,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    voteAverage = voteAverage,
    releaseDate = (releaseDate ?: firstAirDate)?.takeIf { it.isNotBlank() },
    isAdult = adult == true,
    genreIds = genreIds,
)

/** Maps a feed item to a paging row, recording its absolute position for stable ordering. */
fun TmdbMediaDto.toBrowseItem(
    label: String,
    orderIndex: Int,
    mediaType: String,
    fetchedAt: Long,
): BrowseItemEntity = BrowseItemEntity(
    label = label,
    orderIndex = orderIndex,
    mediaId = id,
    mediaType = mediaType,
    title = displayTitle,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    voteAverage = voteAverage,
    releaseDate = (releaseDate ?: firstAirDate)?.takeIf { it.isNotBlank() },
    isAdult = adult == true,
    fetchedAt = fetchedAt,
)

fun BrowseItemEntity.toSummary(): MediaSummary = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = null,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    voteAverage = voteAverage,
    releaseDate = releaseDate,
    imdbRating = imdbRating,
    ratingSource = RatingSource.fromRaw(ratingSource),
    isAdult = isAdult,
)

fun TmdbMediaDto.toPersonSummary(): PersonSummary = PersonSummary(
    id = id,
    name = displayTitle,
    profilePath = profilePath,
    knownForDepartment = knownForDepartment,
)

fun TmdbGenreDto.toDomain(): Genre = Genre(id = id, name = name)

fun TmdbProviderDto.toDomain(): WatchProvider = WatchProvider(
    id = providerId,
    name = providerName,
    logoPath = logoPath,
)
