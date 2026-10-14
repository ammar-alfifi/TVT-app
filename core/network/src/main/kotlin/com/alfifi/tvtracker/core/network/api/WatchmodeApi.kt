package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.WatchmodeSearchResponse
import com.alfifi.tvtracker.core.network.model.WatchmodeSourceDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Watchmode surface (`/api/watchmode/...`) used to resolve the direct per-provider links that the
 * TMDB watch-providers payload does not carry. Optional enrichment: callers must tolerate failure.
 */
interface WatchmodeApi {

    @GET("watchmode/search/")
    suspend fun search(
        @Query("search_value") value: String,
        @Query("search_field") field: String = "imdb_id",
    ): WatchmodeSearchResponse

    @GET("watchmode/title/{id}/sources/")
    suspend fun sources(
        @Path("id") id: Long,
        @Query("region") region: String = "SA",
    ): List<WatchmodeSourceDto>
}
