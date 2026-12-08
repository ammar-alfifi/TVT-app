package com.alfifi.tvtracker.core.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The store is a pair of string codecs plus DataStore glue; the codecs carry the risk, so they are
 * what this test pins: a stable payload, and a malformed entry that never fails the whole row.
 */
class RecommendationFeedbackTest {

    @Test
    fun `keys round-trip and stay sorted`() {
        val encoded = encodeHidden(setOf("tv:45", "movie:123"))

        assertThat(encoded).isEqualTo("movie:123,tv:45")
        assertThat(decodeHidden(encoded)).containsExactly("movie:123", "tv:45")
    }

    @Test
    fun `an empty payload decodes to no hidden titles`() {
        assertThat(decodeHidden(null)).isEmpty()
        assertThat(decodeHidden("")).isEmpty()
    }

    @Test
    fun `a malformed entry is dropped without losing its neighbours`() {
        val raw = "movie:123,,tv:,tv:abc,movie:0,show:9"

        assertThat(decodeHidden(raw)).containsExactly("movie:123", "show:9")
    }
}
