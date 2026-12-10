@file:Suppress("TooManyFunctions") // one small mapper per DTO keeps the aggregate readable.

package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.AgeRating
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CrewMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.ExternalIds
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.ParentalGuideEntry
import com.alfifi.tvtracker.core.domain.model.ParentalSeverity
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.domain.model.Review
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.VideoItem
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.model.ImdbParentsGuideResponse
import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbCastDto
import com.alfifi.tvtracker.core.network.model.TmdbCreatorDto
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
import com.alfifi.tvtracker.core.network.model.TmdbReviewDto
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbVideoDto
import com.alfifi.tvtracker.core.network.model.TmdbVideosDto

/**
 * Cache identity for a title aggregate.
 *
 * Both languages are part of the key: a payload fetched while English titles were selected is not
 * reusable when Arabic is, and the poster gallery inside it is filtered by the poster language.
 */
fun detailsCacheKey(mediaType: String, mediaId: Long): String =
    detailsCacheKey(mediaType, mediaId, TmdbLanguage.snapshot())

/** [detailsCacheKey] over one captured language snapshot, so key and request cannot tear. */
fun detailsCacheKey(
    mediaType: String,
    mediaId: Long,
    languages: TmdbLanguage.Snapshot,
): String = "details|$mediaType|$mediaId|${languages.title}|${languages.poster}"

/** Cache identity for one season payload (titles only — posters do not change per season). */
fun seasonCacheKey(mediaId: Long, seasonNumber: Int): String =
    seasonCacheKey(mediaId, seasonNumber, TmdbLanguage.snapshot())

/** [seasonCacheKey] over one captured language snapshot. */
fun seasonCacheKey(
    mediaId: Long,
    seasonNumber: Int,
    languages: TmdbLanguage.Snapshot,
): String = "season|$mediaId|$seasonNumber|${languages.title}"

internal val TmdbDetailsResponse.displayTitle: String
    get() = title ?: name ?: originalTitle ?: originalName ?: "—"

fun CachedDetailsPayload.toDomain(mediaType: String): MediaDetails = MediaDetails(
    mediaId = details.id,
    mediaType = mediaType,
    title = details.displayTitle,
    originalTitle = details.originalTitle ?: details.originalName,
    tagline = details.tagline?.takeIf { it.isNotBlank() },
    overview = details.overview?.takeIf { it.isNotBlank() },
    posterPath = details.localizedPosterPath(),
    backdropPath = details.backdropPath,
    releaseDate = (details.releaseDate ?: details.firstAirDate)?.takeIf { it.isNotBlank() },
    lastAirDate = details.lastAirDate?.takeIf { it.isNotBlank() },
    runtime = details.runtime ?: details.episodeRunTime.firstOrNull(),
    status = details.status,
    homepage = details.homepage,
    genres = details.genres.map { it.toDomain() },
    externalIds = details.externalIds?.toDomain(),
    imdbRating = imdbRating?.toDomain(),
    numberOfSeasons = details.numberOfSeasons,
    numberOfEpisodes = details.numberOfEpisodes,
    // Specials (season 0) stay as their own presentation entry, sorted last: readable and
    // recordable like any season, but outside the spine and every total (ANIME_SUPPORT Card 6).
    seasons = details.seasons
        .sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }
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
        .filter { it.id != details.id }
        .distinctBy { it.id }
        .take(MAX_SIMILAR)
        .map { it.toSummary(fallbackMediaType = mediaType) },
    reviews = details.reviews.toDomain(),
    providers = providers?.results?.get(REGION).toOffers(),
    networks = details.networks.map { it.toDomain() },
    studios = details.productionCompanies.map { it.toDomain() },
    countries = details.productionCountries.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
    languages = details.spokenLanguages.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
    creators = details.createdBy.map { it.toDomain() },
    ageRating = details.ageRating(),
    isAdult = details.adult == true,
    titleLogoPath = details.images?.titleLogoPath(),
    originCountries = details.originCountry,
    originalLanguage = details.originalLanguage,
    fetchedAt = fetchedAt,
)

fun TmdbSeasonResponse.toDomain(): SeasonDetails = SeasonDetails(
    seasonNumber = seasonNumber,
    name = name,
    overview = overview?.takeIf { it.isNotBlank() },
    posterPath = posterPath,
    episodes = episodes.sortedBy { it.episodeNumber }.map { it.toDomain() },
    numbers = episodes.map { it.episodeNumber }.filter { it >= 1 }.distinct().sorted(),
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

/** `created_by` carries only the person identity; the screen labels the job itself. */
private fun TmdbCreatorDto.toDomain(): CrewMember = CrewMember(
    personId = id,
    name = name,
    job = "Creator",
    department = "Writing",
    profilePath = profilePath,
)

private fun TmdbReviewsDto?.toDomain(): List<Review> = this?.results.orEmpty()
    .asSequence()
    .filter { it.content.isNotBlank() }
    .distinctBy { it.id }
    .sortedByDescending { it.createdAt.orEmpty() }
    .take(MAX_REVIEWS)
    .map { it.toDomain() }
    .toList()

private fun TmdbReviewDto.toDomain(): Review = Review(
    id = id,
    author = authorDetails?.name?.takeIf { it.isNotBlank() } ?: author,
    avatarPath = authorDetails?.avatarPath?.trimStart('/'),
    rating = authorDetails?.rating,
    content = content,
    createdAt = createdAt,
    url = url,
)

private fun TmdbCreditsDto.keyCrew(): List<CrewMember> = crew.asSequence()
    .filter { (it.department ?: "") in KEY_DEPARTMENTS }
    .distinctBy { it.id to it.job }
    .map { it.toDomain() }
    .sortedBy { it.department }
    .toList()

private fun TmdbVideosDto.usableVideos(): List<VideoItem> = results.asSequence()
    .filter { it.site.equals(YOUTUBE, ignoreCase = true) && !it.key.isNullOrBlank() }
    // The key is interpolated into the player's HTML on the app's origin: anything that is not a
    // real YouTube id could break out of the attribute and run script in the viewer.
    .filter { it.key?.matches(YOUTUBE_ID) == true }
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

/**
 * The title logo for the details header: Arabic first (the app's locale), then English, then the
 * language-less art — most-loved wins within each language (MODIFICATIONS §4 header revamp).
 */
internal fun TmdbImagesDto.titleLogoPath(): String? = logos.asSequence()
    .filter { it.filePath.isNotBlank() }
    .sortedWith(
        compareBy<TmdbImageDto> { it.language.logoLanguageRank() }
            .thenByDescending { it.voteAverage ?: 0.0 },
    )
    .firstOrNull()
    ?.filePath

/**
 * The poster the user asked to see: TMDB's `poster_path` is language-neutral, so the localized
 * choice can only come from the `images` block, which the request already filters by the poster
 * language. Falls back to `poster_path` when TMDB has no poster in that language.
 */
internal fun TmdbDetailsResponse.localizedPosterPath(): String? =
    preferredPosterPath(TmdbLanguage.poster) ?: posterPath

/**
 * The best-rated poster in [language]; when TMDB has none, the best of the gallery it did return
 * (the request already narrows it to the preferred language plus English and untranslated art).
 * Null only when the payload carries no posters at all.
 */
internal fun TmdbDetailsResponse.preferredPosterPath(language: String): String? {
    val posters = images?.posters?.filter { it.filePath.isNotBlank() }.orEmpty()
    val exact = posters.filter { it.language == language }
    return (exact.ifEmpty { posters }).maxByOrNull { it.voteAverage ?: 0.0 }?.filePath
}

private fun String?.logoLanguageRank(): Int = when (this) {
    "ar" -> 0
    "en" -> 1
    null, "" -> 2
    else -> 3
}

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

/**
 * All offers for the configured region share the region's JustWatch page link. Tapping any
 * provider chip therefore opens the correct regional offers page — never the title's own website,
 * and never a different platform (see MODIFICATIONS §3).
 */
private fun TmdbRegionProvidersDto?.toOffers(): List<ProviderOffer> {
    if (this == null) return emptyList()
    val regionLink = link?.takeIf { it.isNotBlank() }
    return buildList {
        addAll(flatrate.toOffers(CATEGORY_FLATRATE, regionLink))
        addAll(free.toOffers(CATEGORY_FREE, regionLink))
        addAll(ads.toOffers(CATEGORY_ADS, regionLink))
        addAll(rent.toOffers(CATEGORY_RENT, regionLink))
        addAll(buy.toOffers(CATEGORY_BUY, regionLink))
    }.distinctBy { it.providerId to it.category }
}

private fun List<TmdbProviderDto>.toOffers(
    category: String,
    regionLink: String?,
): List<ProviderOffer> = map { dto ->
    ProviderOffer(
        providerId = dto.providerId,
        name = dto.providerName,
        logoPath = dto.logoPath,
        category = category,
        link = regionLink,
    )
}

private const val REGION = "SA"
private const val YOUTUBE = "YouTube"

/**
 * A YouTube video id.
 *
 * The key is interpolated into the player's HTML on the app's origin, so the guard is about the
 * charset: quotes, angle brackets and spaces are what would let a value break out of the `src`
 * attribute. Length is not enforced — a real id is 11 chars, but rejecting a shorter one would
 * only remove a playable video, and the mapped player is already restricted to the embed host.
 */
private val YOUTUBE_ID = Regex("^[A-Za-z0-9_-]{1,32}$")

private const val MAX_CAST = 30
private const val MAX_CREW = 12
private const val MAX_VIDEOS = 12
private const val MAX_GALLERY = 30
private const val MAX_SIMILAR = 20
private const val MAX_REVIEWS = 20
private const val CATEGORY_FLATRATE = "flatrate"
private const val CATEGORY_FREE = "free"
private const val CATEGORY_ADS = "ads"
private const val CATEGORY_RENT = "rent"
private const val CATEGORY_BUY = "buy"
private val KEY_DEPARTMENTS = setOf("Directing", "Writing", "Production")
private val USABLE_VIDEO_TYPES = setOf(
    "Trailer",
    "Teaser",
    "Clip",
    "Featurette",
    "Behind the Scenes",
    "Bloopers",
)
private val PREFERRED_LANGUAGES = setOf("ar", "en")

/** US certification is the best-populated in TMDB; fall back to whatever country has one. */
private fun TmdbDetailsResponse.ageRating(): AgeRating? {
    val certification = usCertification() ?: anyCertification() ?: return null
    return AgeRating(
        certification = certification,
        display = ageRatingDisplay(certification),
        isMature = certification in MATURE_CERTIFICATIONS ||
            ageRatingDisplay(certification) == "+18" ||
            certification.contains("18"),
    )
}

private fun TmdbDetailsResponse.usCertification(): String? =
    contentRatings?.results
        ?.firstOrNull { it.country == US_COUNTRY }
        ?.rating?.takeIf { it.isNotBlank() }
        ?: releaseDates?.results
            ?.firstOrNull { it.country == US_COUNTRY }
            ?.releaseDates
            ?.firstNotNullOfOrNull { it.certification?.takeIf { cert -> cert.isNotBlank() } }

private fun TmdbDetailsResponse.anyCertification(): String? {
    val all = buildList {
        contentRatings?.results.orEmpty().forEach { entry ->
            entry.rating?.takeIf(String::isNotBlank)?.let { add(it) }
        }
        releaseDates?.results.orEmpty().forEach { result ->
            result.releaseDates.forEach { release ->
                release.certification?.takeIf(String::isNotBlank)?.let { add(it) }
            }
        }
    }
    // Prefer a certification the age scale can map; an arbitrary country's raw code is last.
    return all.firstOrNull { ageRatingDisplay(it) != it } ?: all.firstOrNull()
}

/** Age scale (MODIFICATIONS §5.1); an unmapped scheme (FSK/BBFC/…) shows its own code. */
private fun ageRatingDisplay(certification: String): String = when (certification) {
    "TV-Y" -> "+5"
    "TV-Y7", "TV-G", "G" -> "+7"
    "TV-PG", "PG" -> "+12"
    "TV-14", "PG-13" -> "+16"
    "TV-MA", "R", "NC-17" -> "+18"
    else -> certification
}

/** Normalizes the proxy's parents-guide payload into five stable category keys (the UI owns the wording). */
fun ImdbParentsGuideResponse.toDomain(): ParentsGuide? {
    val entries = categories.mapNotNull { dto ->
        val label = dto.category?.trim()?.lowercase()?.let(CATEGORY_KEYS::get) ?: return@mapNotNull null
        ParentalGuideEntry(
            label = label,
            severity = dto.severity.toSeverity(),
            summary = dto.summary?.takeIf { it.isNotBlank() },
        )
    }
    return entries.takeIf { it.isNotEmpty() }?.let { ParentsGuide(entries = it) }
}

private fun String?.toSeverity(): ParentalSeverity = when (this?.trim()?.lowercase()) {
    "mild" -> ParentalSeverity.MILD
    "moderate" -> ParentalSeverity.MODERATE
    "severe" -> ParentalSeverity.SEVERE
    else -> ParentalSeverity.NONE
}

private const val US_COUNTRY = "US"
private val MATURE_CERTIFICATIONS = setOf("TV-MA", "R", "NC-17")
private val CATEGORY_KEYS = mapOf(
    "sex & nudity" to "sex_nudity",
    "violence & gore" to "violence_gore",
    "profanity" to "profanity",
    "alcohol, drugs & smoking" to "alcohol_drugs",
    "frightening & intense scenes" to "frightening",
)
