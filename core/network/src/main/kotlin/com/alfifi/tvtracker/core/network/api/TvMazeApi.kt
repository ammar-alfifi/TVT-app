package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.TvMazeCastDto
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.network.model.TvMazeShowDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The TVmaze surface, proxied through the same `/api` host as the rest of the app.
 *
 * Characters are the one item kind whose pictures are not on TMDB: TVmaze keeps a portrait of the
 * character in the show's cast, which is exactly what a list of "who played whom" needs.
 */
interface TvMazeApi {

    @GET("tvmaze/lookup/shows")
    suspend fun lookupShow(@Query("imdb") imdbId: String): TvMazeShowDto?

    @GET("tvmaze/singlesearch/shows")
    suspend fun searchShow(@Query("q") query: String): TvMazeShowDto?

    @GET("tvmaze/shows/{id}/cast")
    suspend fun cast(@Path("id") id: Long): List<TvMazeCastDto>

    /** Every episode of the show with its air instant — one read per show, never per episode. */
    @GET("tvmaze/shows/{id}/episodes")
    suspend fun episodes(@Path("id") id: Long): List<TvMazeEpisodeDto>
}
