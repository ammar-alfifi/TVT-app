package com.ammar.tvtracker.core.network

import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path

interface IMDbRatingsApi {
    @GET("ratings/{suffix}.json")
    suspend fun ratingsBucket(@Path("suffix") suffix: String): JsonObject

    @GET("ratings/version.json")
    suspend fun ratingsVersion(): JsonObject
}
