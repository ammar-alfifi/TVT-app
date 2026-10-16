package com.alfifi.tvtracker.core.network.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * `/api/db/v1/season/{series}/{season}` is the app's first per-episode rating source. The payload is
 * served with `cache-control: no-store` (the store is the cache) and evolves independently of the
 * app, so the Retrofit converter's `Json { ignoreUnknownKeys = true }` must tolerate extra fields
 * while the score, the votes, the per-episode `ttl`, an `episode` of `0` and the `stats.imdb == null`
 * marker keep parsing.
 */
class DbSeasonResponseTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the published season payload parses scored, unscored and special episodes`() {
        val payload =
            """
            {"series":"tt0903747","season":5,"count":16,"live":true,"ttl":21600,
             "episodes":[
               {"episode":0,"id":"tt0000000","kind":"episode",
                "series":{"id":"tt0903747","season":5,"episode":0},
                "stats":{"imdb":{"rating":6.5,"votes":10,"confidence":"high",
                  "asOf":"2026-10-16T09:12:00.000Z","source":"imdb-live-proxy","tier":"recent"}},
                "ttl":1800},
               {"episode":14,"id":"tt2301451","kind":"episode","future_field":42,
                "stats":{"imdb":{"rating":9.5,"votes":509822,"provisional":true}},
                "ttl":21600},
               {"episode":15,"id":"tt2301453","stats":{"imdb":null}}
             ]}
            """.trimIndent()

        val parsed = json.decodeFromString(DbSeasonResponse.serializer(), payload)

        assertThat(parsed.series).isEqualTo("tt0903747")
        assertThat(parsed.season).isEqualTo(5)
        assertThat(parsed.episodes).hasSize(3)
        assertThat(parsed.episodes[0].episode).isEqualTo(0)
        assertThat(parsed.episodes[0].stats?.imdb?.rating).isEqualTo(6.5)
        assertThat(parsed.episodes[0].ttl).isEqualTo(1800L)
        assertThat(parsed.episodes[1].stats?.imdb?.rating).isEqualTo(9.5)
        assertThat(parsed.episodes[1].stats?.imdb?.votes).isEqualTo(509822)
        assertThat(parsed.episodes[1].stats?.imdb?.provisional).isTrue()
        assertThat(parsed.episodes[2].stats?.imdb).isNull()
    }
}
