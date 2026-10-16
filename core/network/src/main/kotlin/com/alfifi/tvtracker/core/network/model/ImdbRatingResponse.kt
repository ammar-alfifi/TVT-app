package com.alfifi.tvtracker.core.network.model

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
