package com.ammar.tvtracker.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class OMDBResponse(
    val imdbRating: String? = null,
    val imdbVotes: String? = null,
    val Response: String? = null,
    val Error: String? = null,
)

@Serializable
data class OMDBSeasonResponse(
    val Episodes: List<OMDBEpisodeItem>? = null,
    val Response: String? = null,
)

@Serializable
data class OMDBEpisodeItem(
    val Episode: String? = null,
    val imdbRating: String? = null,
)

interface OMDBApi {
    @GET("omdb")
    suspend fun getRating(@Query("i") imdbId: String): OMDBResponse

    @GET("omdb")
    suspend fun getSeason(
        @Query("i") imdbId: String,
        @Query("Season") season: Int,
    ): OMDBSeasonResponse
}
