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
    /** IMDb rating snapshot when known (see MODIFICATIONS §1); drives the primary badge. */
    val imdbRating: Double? = null,
    /** Source actually shown by the card badge; null falls back to TMDB's [voteAverage]. */
    val ratingSource: RatingSource? = null,
    /** TMDB adult flag, used by the adult-content filter (MODIFICATIONS §5.3). */
    val isAdult: Boolean = false,
    /** TMDB genre ids — persisted on tracking rows to power the profile taste map. */
    val genreIds: List<Int> = emptyList(),
    /** Runtime in minutes (movie length / typical episode length), for the watch-hours estimate. */
    val runtimeMinutes: Int? = null,
)
