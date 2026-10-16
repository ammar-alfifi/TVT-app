package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.DbSeasonResponse
import com.alfifi.tvtracker.core.network.model.DbTitleItem
import com.alfifi.tvtracker.core.network.model.DbTitlesResponse
import com.alfifi.tvtracker.core.network.model.DbTopResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The aggregated IMDb statistics store (`/api/db/v1`) on the unified proxy.
 *
 * It is the app's first rating source: a batched titles lookup (at most fifty ids per request) serves
 * browse/library enrichment, while the single-title lookup serves the details screen, and the season
 * lookup serves per-episode ratings. All three carry the score, the vote count, a confidence tier and
 * `ttl` — the seconds after which the client must ask again. A title the store has not scored yet
 * returns `stats.imdb == null` with a `reason`, and a value it could not refresh is flagged `stale`.
 */
interface DbApi {

    @GET("db/v1/titles")
    suspend fun titles(@Query("ids") ids: String): DbTitlesResponse

    @GET("db/v1/title/{id}")
    suspend fun title(
        @Path("id") id: String,
        @Query("kind") kind: String?,
        @Query("aired") aired: String?,
    ): DbTitleItem

    @GET("db/v1/season/{series}/{season}")
    suspend fun season(
        @Path("series") series: String,
        @Path("season") season: Int,
    ): DbSeasonResponse

    /**
     * The global ranking (`/top`): at most [limit] titles ordered by vote count (`by = "votes"`) or
     * by score (`by = "rating"`), among the titles carrying at least [min] IMDb votes. It is the
     * app's ordering spine for the popularity/rating browse sorts; the answer is taken as published
     * and never re-filtered client-side.
     */
    @GET("db/v1/top")
    suspend fun top(
        @Query("by") by: String,
        @Query("limit") limit: Int,
        @Query("min") min: Int,
    ): DbTopResponse
}
