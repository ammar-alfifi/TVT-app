package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.OmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.OmdbTitleResponse
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * OMDb via the proxy (`/api/omdb`). Used to enumerate a season's episodes (and their IMDb ids) so
 * per-episode IMDb ratings can be resolved from the static shards, and as the last IMDb fallback for
 * a single title.
 */
interface OmdbApi {

    @GET("omdb")
    suspend fun season(
        @Query("i") imdbId: String,
        @Query("Season") season: Int,
    ): OmdbSeasonResponse

    /** Single-title lookup, yielding `imdbRating`/`imdbVotes` when no other IMDb source answered. */
    @GET("omdb")
    suspend fun title(
        @Query("i") imdbId: String,
    ): OmdbTitleResponse
}
