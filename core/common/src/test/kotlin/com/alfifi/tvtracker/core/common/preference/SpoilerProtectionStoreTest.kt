package com.alfifi.tvtracker.core.common.preference

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The per-series spoiler map codec: id-sorted pairs, unreadable pairs dropped. */
class SpoilerProtectionStoreTest {

    @Test
    fun `round-trips the override map`() {
        val overrides = mapOf(1396L to true, 42L to false)

        assertThat(decodeSpoilerOverrides(encodeSpoilerOverrides(overrides))).isEqualTo(overrides)
    }

    @Test
    fun `encoding is id-sorted with a flag per pair`() {
        assertThat(encodeSpoilerOverrides(mapOf(9L to false, 2L to true))).isEqualTo("2=1,9=0")
    }

    @Test
    fun `absent or empty storage decodes to no overrides`() {
        assertThat(decodeSpoilerOverrides(null)).isEmpty()
        assertThat(decodeSpoilerOverrides("")).isEmpty()
    }

    @Test
    fun `unreadable pairs are dropped instead of failing the map`() {
        assertThat(decodeSpoilerOverrides("7=1,broken,8=x,=1,9=-3,10=0"))
            .containsExactlyEntriesIn(mapOf(7L to true, 10L to false))
    }
}
