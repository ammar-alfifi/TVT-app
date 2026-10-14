package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * IMDb rating via the proxy (`/api/imdb-rating?id=tt…`). The worker scrapes IMDb and transparently
 * falls back to OMDb and then MDBList, so the client only ever sees one endpoint.
 */
interface ImdbRatingApi {

    @GET("imdb-rating")
    suspend fun rating(@Query("id") imdbId: String): ImdbRatingResponse
}
