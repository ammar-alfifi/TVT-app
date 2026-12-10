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
    val releaseDate: String?,
    /** IMDb rating snapshot when known (see MODIFICATIONS §1); drives the primary badge. */
    val imdbRating: Double? = null,
    /** Number of IMDb votes behind [imdbRating] when known; drives the "most popular" ordering. */
    val imdbVotes: Int? = null,
    /** Source actually shown by the card badge; null when no IMDb snapshot is known yet. */
    val ratingSource: RatingSource? = null,
    /** TMDB adult flag, used by the adult-content filter (MODIFICATIONS §5.3). */
    val isAdult: Boolean = false,
    /** TMDB genre ids — persisted on tracking rows to power the profile taste map. */
    val genreIds: List<Int> = emptyList(),
    /** Runtime in minutes (movie length / typical episode length), for the watch-hours estimate. */
    val runtimeMinutes: Int? = null,
    /**
     * Raw TMDB origin countries (`origin_country`, e.g. `JP`) — the stored input of the anime
     * classification (ANIME_SUPPORT §2), never the derived flag: toggling «include donghua»
     * reclassifies from this raw value with no re-enrichment. Empty means unknown.
     */
    val originCountries: List<String> = emptyList(),
    /** Raw TMDB original language (`ja`/`zh`/`ko`/…); null means unknown. */
    val originalLanguage: String? = null,
)
