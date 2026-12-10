package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbPagedResponse(
    val page: Int = 1,
    val results: List<TmdbMediaDto> = emptyList(),
    @SerialName("total_pages") val totalPages: Int? = null,
    @SerialName("total_results") val totalResults: Int? = null,
)

/**
 * TMDB list-result item. TMDB returns snake_case keys, normalized here via `@SerialName`;
 * the same shape covers movie, series and person hits from multi-search.
 */
@Serializable
data class TmdbMediaDto(
    val id: Long,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    val adult: Boolean? = null,
    /** Origin country codes (`["JP"]`) — the raw input of the anime classification. */
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    /** Original language (`ja`/`zh`/`ko`/…) — the other raw input of the classification. */
    @SerialName("original_language") val originalLanguage: String? = null,
    /** TMDB popularity — merges the per-language anime scopes by one global order. */
    val popularity: Double? = null,
    /**
     * TMDB vote count — ordering key only (like [popularity]): the Anime tab's most-voted
     * chart merges kinds/languages by it. Never displayed; every shown statistic is IMDb's.
     */
    @SerialName("vote_count") val voteCount: Int? = null,
)

@Serializable
data class TmdbGenreListResponse(
    val genres: List<TmdbGenreDto> = emptyList(),
)

@Serializable
data class TmdbGenreDto(
    val id: Int,
    val name: String,
)

@Serializable
data class TmdbWatchProvidersResponse(
    val results: List<TmdbProviderDto> = emptyList(),
)

@Serializable
data class TmdbProviderDto(
    @SerialName("provider_id") val providerId: Int,
    @SerialName("provider_name") val providerName: String,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("display_priority") val displayPriority: Int? = null,
)

@Serializable
data class TmdbPersonResponse(
    val id: Long,
    val name: String,
    val biography: String? = null,
    val birthday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("combined_credits") val combinedCredits: TmdbCombinedCredits? = null,
)

@Serializable
data class TmdbCombinedCredits(
    val cast: List<TmdbMediaDto> = emptyList(),
    val crew: List<TmdbMediaDto> = emptyList(),
)
