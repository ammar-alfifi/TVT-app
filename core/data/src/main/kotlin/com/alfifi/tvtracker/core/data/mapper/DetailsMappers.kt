@file:Suppress("TooManyFunctions") // one small mapper per DTO keeps the aggregate readable.

package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CrewMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.ExternalIds
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.VideoItem
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbCastDto
import com.alfifi.tvtracker.core.network.model.TmdbCreditsDto
import com.alfifi.tvtracker.core.network.model.TmdbCrewDto
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbImageDto
import com.alfifi.tvtracker.core.network.model.TmdbImagesDto
import com.alfifi.tvtracker.core.network.model.TmdbNetworkDto
import com.alfifi.tvtracker.core.network.model.TmdbProviderDto
import com.alfifi.tvtracker.core.network.model.TmdbRegionProvidersDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbVideoDto
import com.alfifi.tvtracker.core.network.model.TmdbVideosDto

/** Cache identity for a title aggregate — stable across languages and app versions. */
fun detailsCacheKey(mediaType: String, mediaId: Long, language: String): String =
    "details|$mediaType|$mediaId|$language"

/** Cache identity for one season payload. */
fun seasonCacheKey(mediaId: Long, seasonNumber: Int, language: String): String =
    "season|$mediaId|$seasonNumber|$language"

internal val TmdbDetailsResponse.displayTitle: String
    get() = title ?: name ?: originalTitle ?: originalName ?: "—"

fun CachedDetailsPayload.toDomain(mediaType: String): MediaDetails = MediaDetails(
    mediaId = details.id,
    mediaType = mediaType,
    title = details.displayTitle,
    originalTitle = details.originalTitle ?: details.originalName,
    tagline = details.tagline?.takeIf { it.isNotBlank() },
    overview = details.overview?.takeIf { it.isNotBlank() },
    posterPath = details.posterPath,
    backdropPath = details.backdropPath,
    voteAverage = details.voteAverage,
    voteCount = details.voteCount,
    releaseDate = (details.releaseDate ?: details.firstAirDate)?.takeIf { it.isNotBlank() },
    runtime = details.runtime ?: details.episodeRunTime.firstOrNull(),
    status = details.status,
    homepage = details.homepage,
    genres = details.genres.map { it.toDomain() },
    externalIds = details.externalIds?.toDomain(),
    imdbRating = imdbRating?.toDomain(),
    numberOfSeasons = details.numberOfSeasons,
    numberOfEpisodes = details.numberOfEpisodes,
    seasons = details.seasons
        .filter { it.seasonNumber > 0 }
        .sortedBy { it.seasonNumber }
        .map { it.toDomain() },
    cast = details.credits?.cast.orEmpty()
        .sortedBy { it.order ?: Int.MAX_VALUE }
        .take(MAX_CAST)
        .map { it.toDomain() },
    crew = details.credits?.keyCrew().orEmpty(),
    videos = details.videos?.usableVideos().orEmpty(),
    images = details.images?.gallery().orEmpty(),
    recommendations = details.recommendations?.results.orEmpty()
        .map { it.toSummary(fallbackMediaType = mediaType) },
    similar = details.similar?.results.orEmpty()
        .map { it.toSummary(fallbackMediaType = mediaType) },
    providers = providers?.results?.get(REGION).toOffers(watchmodeLinks),
    networks = details.networks.map { it.toDomain() },
    fetchedAt = fetchedAt,
)

fun TmdbSeasonResponse.toDomain(): SeasonDetails = SeasonDetails(
    seasonNumber = seasonNumber,
    name = name,
    overview = overview?.takeIf { it.isNotBlank() },
    posterPath = posterPath,
    episodes = episodes.sortedBy { it.episodeNumber }.map { it.toDomain() },
)

private fun TmdbEpisodeDto.toDomain(): EpisodeItem = EpisodeItem(
    episodeId = id,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    name = name,
    overview = overview?.takeIf { it.isNotBlank() },
    stillPath = stillPath,
    airDate = airDate?.takeIf { it.isNotBlank() },
    runtime = runtime,
    voteAverage = voteAverage,
)

private fun TmdbExternalIdsDto.toDomain(): ExternalIds = ExternalIds(
    imdbId = imdbId?.takeIf { it.isNotBlank() },
    tvdbId = tvdbId,
    facebookId = facebookId,
    instagramId = instagramId,
    twitterId = twitterId,
)

private fun ImdbRatingResponse.toDomain(): ImdbRating? {
    val value = rating ?: return null
    return ImdbRating(rating = value, votes = votes, source = source)
}

private fun TmdbCastDto.toDomain(): CastMember = CastMember(
    personId = id,
    name = name,
    character = character?.takeIf { it.isNotBlank() },
    profilePath = profilePath,
    order = order ?: Int.MAX_VALUE,
)

private fun TmdbCrewDto.toDomain(): CrewMember = CrewMember(
    personId = id,
    name = name,
    job = job,
    department = department,
    profilePath = profilePath,
)

private fun TmdbCreditsDto.keyCrew(): List<CrewMember> = crew.asSequence()
    .filter { (it.department ?: "") in KEY_DEPARTMENTS }
    .distinctBy { it.id to it.job }
    .map { it.toDomain() }
    .sortedBy { it.department }
    .toList()

private fun TmdbVideosDto.usableVideos(): List<VideoItem> = results.asSequence()
    .filter { it.site.equals(YOUTUBE, ignoreCase = true) && !it.key.isNullOrBlank() }
    .filter { (it.type ?: "") in USABLE_VIDEO_TYPES }
    .sortedWith(
        compareByDescending<TmdbVideoDto> { it.official }
            .thenByDescending { (it.language ?: "") in PREFERRED_LANGUAGES },
    )
    .distinctBy { it.key }
    .take(MAX_VIDEOS)
    .map {
        VideoItem(
            key = it.key.orEmpty(),
            name = it.name,
            site = it.site,
            type = it.type,
            official = it.official,
        )
    }
    .toList()

private fun TmdbImagesDto.gallery(): List<ImageItem> = (backdrops + stills).asSequence()
    .filter { it.filePath.isNotBlank() }
    .distinctBy { it.filePath }
    .sortedByDescending { it.voteAverage ?: 0.0 }
    .take(MAX_GALLERY)
    .map { it.toDomain() }
    .toList()

private fun TmdbImageDto.toDomain(): ImageItem = ImageItem(
    filePath = filePath,
    width = width,
    height = height,
    language = language,
)

private fun TmdbSeasonSummaryDto.toDomain(): SeasonSummary = SeasonSummary(
    seasonNumber = seasonNumber,
    name = name,
    overview = overview?.takeIf { it.isNotBlank() },
    posterPath = posterPath,
    airDate = airDate?.takeIf { it.isNotBlank() },
    episodeCount = episodeCount,
)

private fun TmdbNetworkDto.toDomain(): WatchProvider = WatchProvider(
    id = id.toInt(),
    name = name,
    logoPath = logoPath,
)

private fun TmdbRegionProvidersDto?.toOffers(links: Map<String, String>): List<ProviderOffer> {
    if (this == null) return emptyList()
    return buildList {
        addAll(flatrate.toOffers(CATEGORY_FLATRATE, links))
        addAll(free.toOffers(CATEGORY_FREE, links))
        addAll(ads.toOffers(CATEGORY_ADS, links))
        addAll(rent.toOffers(CATEGORY_RENT, links))
        addAll(buy.toOffers(CATEGORY_BUY, links))
    }.distinctBy { it.providerId to it.category }
}

private fun List<TmdbProviderDto>.toOffers(
    category: String,
    links: Map<String, String>,
): List<ProviderOffer> = map { dto ->
    ProviderOffer(
        providerId = dto.providerId,
        name = dto.providerName,
        logoPath = dto.logoPath,
        category = category,
        link = links[dto.providerName],
    )
}

private const val REGION = "SA"
private const val YOUTUBE = "YouTube"
private const val MAX_CAST = 30
private const val MAX_CREW = 12
private const val MAX_VIDEOS = 12
private const val MAX_GALLERY = 30
private const val CATEGORY_FLATRATE = "flatrate"
private const val CATEGORY_FREE = "free"
private const val CATEGORY_ADS = "ads"
private const val CATEGORY_RENT = "rent"
private const val CATEGORY_BUY = "buy"
private val KEY_DEPARTMENTS = setOf("Directing", "Writing", "Production")
private val USABLE_VIDEO_TYPES = setOf("Trailer", "Teaser", "Clip", "Featurette")
private val PREFERRED_LANGUAGES = setOf("ar", "en")
