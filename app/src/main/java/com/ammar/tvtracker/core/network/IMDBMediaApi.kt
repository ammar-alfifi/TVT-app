package com.ammar.tvtracker.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path

@Serializable
data class IMDBMediaResponse(
    val url: String? = null,
    val video_url: String? = null,
    val video: String? = null,
    val trailer: String? = null,
    val src: String? = null,
    val images: List<String>? = null,
)

interface IMDBMediaApi {
    @GET("imdb-media/{imdbId}")
    suspend fun media(@Path("imdbId") imdbId: String): JsonObject
}
