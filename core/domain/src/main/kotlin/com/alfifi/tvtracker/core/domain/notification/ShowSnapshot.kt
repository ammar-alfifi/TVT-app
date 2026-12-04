package com.alfifi.tvtracker.core.domain.notification

/** One season, as the release detector sees it. */
data class SeasonSnapshot(
    val number: Int,
    val airDate: String?,
    val episodeCount: Int,
)

/** One aired or upcoming episode. Dates are raw source dates, parsed in the detector's zone. */
data class EpisodeSnapshot(
    val id: Long,
    val title: String?,
    val season: Int,
    val number: Int,
    val airDate: String?,
)

/** Everything a release check needs about one show. */
data class ShowSnapshot(
    val title: String,
    val posterPath: String?,
    val seasonCount: Int?,
    val seasons: List<SeasonSnapshot>,
    val lastAired: EpisodeSnapshot?,
    val next: EpisodeSnapshot?,
)

/** One credit returned for a followed person. */
data class PersonCredit(
    val id: Long,
    val title: String,
    val mediaType: String,
    val artPath: String?,
    val releaseDate: String?,
)
