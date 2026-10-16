package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `append_to_response=content_ratings` (series) — one row per country. */
@Serializable
data class TmdbContentRatingsDto(
    val results: List<TmdbContentRatingDto> = emptyList(),
)

@Serializable
data class TmdbContentRatingDto(
    @SerialName("iso_3166_1") val country: String? = null,
    val rating: String? = null,
)

/** `append_to_response=release_dates` (movies) — certifications per country. */
@Serializable
data class TmdbReleaseDatesDto(
    val results: List<TmdbReleaseDateResultDto> = emptyList(),
)

@Serializable
data class TmdbReleaseDateResultDto(
    @SerialName("iso_3166_1") val country: String? = null,
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDateDto> = emptyList(),
)

@Serializable
data class TmdbReleaseDateDto(
    val certification: String? = null,
    val type: Int? = null,
)

/**
 * `/api/imdb-parents-guide?id=tt…` — the normalized IMDb parents guide (MODIFICATIONS §5.2).
 * The proxy scrapes IMDb and returns one entry per category with an English severity word.
 */
@Serializable
data class ImdbParentsGuideResponse(
    val id: String? = null,
    val categories: List<ParentsGuideCategoryDto> = emptyList(),
    val error: String? = null,
)

@Serializable
data class ParentsGuideCategoryDto(
    val category: String? = null,
    val severity: String? = null,
    val summary: String? = null,
)
