package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.CinemetaResponse
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * Cinemeta (Stremio) meta endpoint: `https://v3-cinemeta.strem.io/meta/{type}/{tt…}.json`.
 * Keyless, unthrottled in practice and CDN-cached for three hours. The absolute URL is used because
 * Cinemeta lives on a different host than the unified `/api/` proxy.
 */
interface CinemetaApi {

    @GET("https://v3-cinemeta.strem.io/meta/{type}/{imdbId}.json")
    suspend fun meta(
        @Path("type") type: String,
        @Path("imdbId") imdbId: String,
    ): CinemetaResponse
}
