package com.alfifi.tvtracker.core.domain.model

/** Domain-facing snapshot of a movie/series needed for cards & grids. */
data class MediaSummary(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val originalTitle: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val overview: String?,
    val voteAverage: Double?,
    val releaseDate: String?,
)
