package com.alfifi.tvtracker.core.network.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * The published `ratings/version.json` grew `shardCount`/`titles` alongside `updated`. The Retrofit
 * converter uses `Json { ignoreUnknownKeys = true }`, so the extra fields must be tolerated while
 * `updated` — the staleness key the repository invalidates against — keeps parsing.
 */
class RatingsVersionResponseTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the published version payload parses updated and tolerates the new fields`() {
        val payload = """{"updated":1792080202190,"shardCount":100,"titles":1721046}"""

        val parsed = json.decodeFromString(RatingsVersionResponse.serializer(), payload)

        assertThat(parsed.updated).isEqualTo(1792080202190L)
    }

    @Test
    fun `a payload with only updated still parses`() {
        val parsed = json.decodeFromString(
            RatingsVersionResponse.serializer(),
            """{"updated":123}""",
        )

        assertThat(parsed.updated).isEqualTo(123L)
    }
}
