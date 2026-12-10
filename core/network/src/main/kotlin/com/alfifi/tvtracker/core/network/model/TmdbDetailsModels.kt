package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Full title payload (`/movie/{id}` or `/tv/{id}` with `append_to_response`). One shape covers
 * both kinds; movie-only and tv-only fields are nullable/defaulted.
 */
@Serializable
data class TmdbDetailsResponse(
    val id: Long,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val status: String? = null,
    val homepage: String? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
    @SerialName("external_ids") val externalIds: TmdbExternalIdsDto? = null,
    val credits: TmdbCreditsDto? = null,
    val recommendations: TmdbPagedResponse? = null,
    val similar: TmdbPagedResponse? = null,
    @SerialName("created_by") val createdBy: List<TmdbCreatorDto> = emptyList(),
    val reviews: TmdbReviewsDto? = null,
    @SerialName("production_countries") val productionCountries: List<TmdbCountryDto> = emptyList(),
    @SerialName("spoken_languages") val spokenLanguages: List<TmdbLanguageDto> = emptyList(),
    val videos: TmdbVideosDto? = null,
    val images: TmdbImagesDto? = null,
    val networks: List<TmdbNetworkDto> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbNetworkDto> = emptyList(),
    @SerialName("content_ratings") val contentRatings: TmdbContentRatingsDto? = null,
    @SerialName("release_dates") val releaseDates: TmdbReleaseDatesDto? = null,
    val adult: Boolean? = null,
    /**
     * The title's own origin countries — the list payloads carry the same field as an array;
     * details keep it on the title itself (unlike [TmdbNetworkDto.originCountry], which is one
     * company's/network's country). Raw input of the anime classification.
     */
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
)

@Serializable
data class TmdbSeasonSummaryDto(
    val id: Long,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
)

@Serializable
data class TmdbExternalIdsDto(
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("tvdb_id") val tvdbId: Long? = null,
    @SerialName("facebook_id") val facebookId: String? = null,
    @SerialName("instagram_id") val instagramId: String? = null,
    @SerialName("twitter_id") val twitterId: String? = null,
)

@Serializable
data class TmdbCreditsDto(
    val cast: List<TmdbCastDto> = emptyList(),
    val crew: List<TmdbCrewDto> = emptyList(),
)

@Serializable
data class TmdbCastDto(
    val id: Long,
    val name: String,
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    val order: Int? = null,
)

@Serializable
data class TmdbCrewDto(
    val id: Long,
    val name: String,
    val job: String? = null,
    val department: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbVideosDto(
    val results: List<TmdbVideoDto> = emptyList(),
)

@Serializable
data class TmdbVideoDto(
    val id: String? = null,
    val key: String? = null,
    val name: String? = null,
    val site: String? = null,
    val type: String? = null,
    val official: Boolean = false,
    @SerialName("iso_639_1") val language: String? = null,
)

@Serializable
data class TmdbImagesDto(
    val backdrops: List<TmdbImageDto> = emptyList(),
    val posters: List<TmdbImageDto> = emptyList(),
    val logos: List<TmdbImageDto> = emptyList(),
    val stills: List<TmdbImageDto> = emptyList(),
    val profiles: List<TmdbImageDto> = emptyList(),
)

@Serializable
data class TmdbImageDto(
    @SerialName("file_path") val filePath: String,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("iso_639_1") val language: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
)

@Serializable
data class TmdbNetworkDto(
    val id: Long,
    val name: String,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("origin_country") val originCountry: String? = null,
)

/** `/movie/{id}/watch/providers` or `/tv/{id}/watch/providers` — keyed by ISO region. */
@Serializable
data class TmdbTitleWatchProvidersResponse(
    val id: Long? = null,
    val results: Map<String, TmdbRegionProvidersDto> = emptyMap(),
)

@Serializable
data class TmdbRegionProvidersDto(
    val link: String? = null,
    val flatrate: List<TmdbProviderDto> = emptyList(),
    val free: List<TmdbProviderDto> = emptyList(),
    val ads: List<TmdbProviderDto> = emptyList(),
    val rent: List<TmdbProviderDto> = emptyList(),
    val buy: List<TmdbProviderDto> = emptyList(),
)

/** `/tv/{id}/season/{n}` with episodes. */
@Serializable
data class TmdbSeasonResponse(
    val id: Long? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val episodes: List<TmdbEpisodeDto> = emptyList(),
)

@Serializable
data class TmdbEpisodeDto(
    val id: Long,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
)

/** `created_by` (series only) — the show's creators, with the same shape as a crew credit. */
@Serializable
data class TmdbCreatorDto(
    val id: Long,
    val name: String,
    @SerialName("profile_path") val profilePath: String? = null,
)

/** `production_countries` — ISO 3166-1 country codes plus display names. */
@Serializable
data class TmdbCountryDto(
    @SerialName("iso_3166_1") val code: String? = null,
    val name: String,
)

/** `spoken_languages` — ISO 639-1 codes plus English display names. */
@Serializable
data class TmdbLanguageDto(
    @SerialName("iso_639_1") val code: String? = null,
    val name: String,
)

/** `/reviews` (appended) — one page of community reviews. */
@Serializable
data class TmdbReviewsDto(
    val page: Int = 1,
    val results: List<TmdbReviewDto> = emptyList(),
    @SerialName("total_pages") val totalPages: Int? = null,
    @SerialName("total_results") val totalResults: Int? = null,
)

@Serializable
data class TmdbReviewDto(
    val id: String,
    val author: String,
    @SerialName("author_details") val authorDetails: TmdbReviewAuthorDto? = null,
    val content: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val url: String? = null,
)

@Serializable
data class TmdbReviewAuthorDto(
    val name: String? = null,
    val username: String? = null,
    @SerialName("avatar_path") val avatarPath: String? = null,
    val rating: Double? = null,
)
