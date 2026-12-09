package com.alfifi.tvtracker.feature.details.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The hero never prints a denominator smaller than its numerator. */
class WatchedProgressTest {

    @Test
    fun `watched inside the list keeps the normal fraction`() {
        assertThat(watchedProgress(watched = 3, total = 10))
            .isEqualTo(WatchedProgress(watched = 3, total = 10, outside = null))
    }

    @Test
    fun `more watched than listed drops the denominator and names the surplus`() {
        val progress = watchedProgress(watched = 121, total = 118)

        assertThat(progress?.total).isNull()
        assertThat(progress?.outside).isEqualTo(3)
    }

    @Test
    fun `an unknown total falls back to the watched number itself`() {
        assertThat(watchedProgress(watched = 4, total = null))
            .isEqualTo(WatchedProgress(watched = 4, total = 4, outside = null))
    }

    @Test
    fun `nothing watched is not a progress figure`() {
        assertThat(watchedProgress(watched = 0, total = 10)).isNull()
    }
}
