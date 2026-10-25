package com.alfifi.tvtracker.feature.library.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The rail's dismissal payload: what a fresh install reads and what survives a damaged store. */
class ContinueWatchingPreferencesStoreTest {

    @Test
    fun `dismissals round-trip through the stored payload`() {
        val dismissed = mapOf(42L to 5, 7L to 0)

        assertThat(decodeDismissed(encodeDismissed(dismissed))).isEqualTo(dismissed)
    }

    @Test
    fun `a fresh install has no dismissals`() {
        assertThat(decodeDismissed(null)).isEmpty()
        assertThat(decodeDismissed("")).isEmpty()
    }

    @Test
    fun `unreadable pairs are dropped without losing the readable ones`() {
        assertThat(decodeDismissed("7=2,broken,8=x,=3,9=-1,10=4"))
            .containsExactly(7L, 2, 10L, 4)
    }

    @Test
    fun `the payload is id-sorted so equal maps write equal strings`() {
        assertThat(encodeDismissed(mapOf(9L to 1, 2L to 3))).isEqualTo("2=3,9=1")
    }
}
