package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.ImdbParentsGuideResponse
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * IMDb parents guide via the proxy (`/api/imdb-parents-guide?id=tt…`). The endpoint normalizes the
 * guide into five categories with a severity word; when it is unavailable the UI falls back to the
 * external IMDb parents-guide page (MODIFICATIONS §5.2).
 */
interface ImdbParentsGuideApi {

    @GET("imdb-parents-guide")
    suspend fun guide(@Query("id") imdbId: String): ImdbParentsGuideResponse
}
