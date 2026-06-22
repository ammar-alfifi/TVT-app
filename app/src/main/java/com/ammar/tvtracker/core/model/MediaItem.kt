package com.ammar.tvtracker.core.model

import kotlinx.serialization.Serializable

enum class MediaType { MOVIE, TV }

@Serializable
data class MediaItem(
    val id: Int,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val voteAverage: Double? = null,
    val voteCount: Int? = null,
    val genreIds: List<Int> = emptyList(),
    val genreNames: List<String> = emptyList(),
    val imdbId: String? = null,
    val normalizedRating: Double? = null,
    val normalizedVotes: Int? = null,
)

@Serializable
data class Genre(
    val id: Int,
    val name: String,
)

@Serializable
data class CastMember(
    val id: Int,
    val name: String,
    val character: String? = null,
    val profilePath: String? = null,
    val order: Int = 0,
)

@Serializable
data class Season(
    val id: Int,
    val seasonNumber: Int,
    val name: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val episodeCount: Int = 0,
    val airDate: String? = null,
)

@Serializable
data class Episode(
    val id: Int,
    val episodeNumber: Int,
    val seasonNumber: Int,
    val name: String? = null,
    val overview: String? = null,
    val stillPath: String? = null,
    val airDate: String? = null,
    val voteAverage: Double? = null,
)

@Serializable
data class WatchProvider(
    val providerId: Int,
    val providerName: String,
    val logoPath: String? = null,
    val displayPriority: Int = 0,
)

@Serializable
data class PaginatedResult<T>(
    val page: Int,
    val results: List<T>,
    val totalPages: Int = 0,
    val totalResults: Int = 0,
)
