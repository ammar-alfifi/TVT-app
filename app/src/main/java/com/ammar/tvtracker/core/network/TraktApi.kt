package com.ammar.tvtracker.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class TraktRating(
    val rating: Double? = null,
    val votes: Int? = null,
)

@Serializable
data class TraktTrendingMovie(val movie: TraktTrendingItemData, val watchers: Int = 0)

@Serializable
data class TraktTrendingShow(val show: TraktTrendingItemData, val watchers: Int = 0)

@Serializable
data class TraktTrendingItemData(
    val title: String? = null,
    val overview: String? = null,
    val rating: Double? = null,
    val ids: TraktIds? = null,
    val released: String? = null,
    @SerialName("first_aired") val firstAired: String? = null,
    val genres: List<String>? = null,
)

@Serializable
data class TraktIds(val tmdb: Int? = null, val imdb: String? = null)

interface TraktApi {
    @GET("trakt/movies/trending")
    suspend fun trendingMovies(@Query("limit") limit: Int = 250, @Query("page") page: Int = 1): List<TraktTrendingMovie>

    @GET("trakt/shows/trending")
    suspend fun trendingShows(@Query("limit") limit: Int = 250, @Query("page") page: Int = 1): List<TraktTrendingShow>

    @GET("trakt/movies/{id}/ratings")
    suspend fun movieRatings(@Path("id") id: String): TraktRating?

    @GET("trakt/shows/{id}/ratings")
    suspend fun showRatings(@Path("id") id: String): TraktRating?
}
