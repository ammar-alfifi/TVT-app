package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `/api/imdb-rating?id=tt…` — the proxy scrapes IMDb and falls back to OMDb then MDBList, so
 * [source] tells us which path answered (useful for diagnostics and the "partial success" tests).
 */
@Serializable
data class ImdbRatingResponse(
    val rating: Double? = null,
    val votes: Int? = null,
    val source: String? = null,
    val error: String? = null,
)

/** `/api/watchmode/search/?search_value=tt…&search_field=imdb_id`. */
@Serializable
data class WatchmodeSearchResponse(
    @SerialName("title_results") val titleResults: List<WatchmodeTitleDto> = emptyList(),
    @SerialName("people_results") val peopleResults: List<WatchmodePersonDto> = emptyList(),
)

@Serializable
data class WatchmodeTitleDto(
    val id: Long,
    val name: String? = null,
    val type: String? = null,
    val year: Int? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("tmdb_id") val tmdbId: Long? = null,
    @SerialName("tmdb_type") val tmdbType: String? = null,
)

@Serializable
data class WatchmodePersonDto(
    val id: Long,
    val name: String? = null,
)

/** `/api/watchmode/title/{id}/sources/?region=SA` — one entry per provider offer. */
@Serializable
data class WatchmodeSourceDto(
    @SerialName("source_id") val sourceId: Int? = null,
    val name: String? = null,
    val type: String? = null,
    val region: String? = null,
    @SerialName("web_url") val webUrl: String? = null,
    val format: String? = null,
    val price: Double? = null,
)
