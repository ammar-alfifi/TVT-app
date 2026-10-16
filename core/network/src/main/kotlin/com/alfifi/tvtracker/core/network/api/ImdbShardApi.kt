package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.RatingsVersionResponse
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * The published IMDb rating shards (`https://shownow.pages.dev/ratings/{NN}.json`), generated daily
 * from `datasets.imdbws.com/title.ratings.tsv.gz` and split by the last two digits of the numeric
 * IMDb id. A shard is a bare object `{"tt0000100":[4.7,81], …}` where the value is `[rating, votes]`.
 *
 * The leading `/` on each path intentionally escapes the `/api/` base URL so these hit the static
 * Pages assets (not the proxy function).
 */
interface ImdbShardApi {

    @GET("/ratings/{shard}.json")
    suspend fun shard(@Path("shard") shard: String): Map<String, List<Double>>

    @GET("/ratings/version.json")
    suspend fun version(): RatingsVersionResponse
}
