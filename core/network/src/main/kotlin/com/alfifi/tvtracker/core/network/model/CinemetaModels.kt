package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `https://v3-cinemeta.strem.io/meta/{movie|series}/{tt…}.json` — Stremio's keyless Cinemeta meta.
 * Used as an IMDb rating source for single titles (see `docs/IMDB_RATINGS_SOURCES.md` §10–11).
 *
 * Only [CinemetaMeta.imdbRating] (real IMDb data for movies/series) is ever read as a rating. The
 * per-episode `videos[].rating` field is TheTVDB data — frequently the literal `"0"` for a whole
 * season — so it is intentionally *not* mapped here and can never leak in as an IMDb score.
 */
@Serializable
data class CinemetaResponse(
    @SerialName("meta") val meta: CinemetaMeta? = null,
)

@Serializable
data class CinemetaMeta(
    @SerialName("id") val id: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("name") val name: String? = null,
    /** Real IMDb average for the title, e.g. `"9.3"`; blank/absent for ~20% of recent titles. */
    @SerialName("imdbRating") val imdbRating: String? = null,
    @SerialName("videos") val videos: List<CinemetaVideoDto> = emptyList(),
)

/**
 * One episode entry from Cinemeta's `meta.videos`.
 *
 * The response also carries a `rating` field, but it is TheTVDB's episode score, not IMDb's (it can
 * be `"0"` for an entire season). It is deliberately omitted from this DTO so no code path can treat
 * it as an IMDb rating.
 */
@Serializable
data class CinemetaVideoDto(
    @SerialName("season") val season: Int = 0,
    @SerialName("episode") val episode: Int = 0,
    @SerialName("name") val name: String? = null,
    @SerialName("released") val released: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("thumbnail") val thumbnail: String? = null,
    @SerialName("tvdb_id") val tvdbId: Long? = null,
)
