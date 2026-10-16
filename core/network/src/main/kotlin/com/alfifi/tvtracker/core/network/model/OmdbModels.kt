package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `/api/omdb?i=tt…&Season=N` — the episode catalogue for one season, used as the bridge from a
 * series IMDb id to its per-episode IMDb ids (which then resolve against the rating shards).
 * The proxy injects the API key; the client never sees it.
 */
@Serializable
data class OmdbSeasonResponse(
    @SerialName("Episodes") val episodes: List<OmdbEpisodeDto> = emptyList(),
    @SerialName("Response") val response: String? = null,
)

@Serializable
data class OmdbEpisodeDto(
    @SerialName("Episode") val episode: Int = 0,
    @SerialName("imdbID") val imdbId: String? = null,
    @SerialName("imdbRating") val imdbRating: String? = null,
)

/**
 * `/api/omdb?i=tt…` — a single-title lookup. The final IMDb fallback for a title when neither the
 * shards nor Cinemeta nor the live proxy could answer. OMDb reports failures inside a 200 body
 * ([response]/[error]) rather than as an HTTP status.
 */
@Serializable
data class OmdbTitleResponse(
    @SerialName("imdbRating") val imdbRating: String? = null,
    @SerialName("imdbVotes") val imdbVotes: String? = null,
    @SerialName("Response") val response: String? = null,
    @SerialName("Error") val error: String? = null,
)
