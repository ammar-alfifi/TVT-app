package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** TMDB surface exposed via the unified proxy `/api/tmdb/...`. */
interface TmdbApi {

    @GET("tmdb/trending/movie/week")
    suspend fun trendingMovies(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/trending/tv/week")
    suspend fun trendingSeries(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/discover/{mediaType}")
    suspend fun discover(
        @Path("mediaType") mediaType: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_watch_monetization_types") monetization: String? = null,
        @Query("watch_region") watchRegion: String? = null,
    ): TmdbPagedResponse

    @GET("tmdb/search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/search/movie")
    suspend fun searchMovies(
        @Query("query") query: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/search/tv")
    suspend fun searchSeries(
        @Query("query") query: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse
}
