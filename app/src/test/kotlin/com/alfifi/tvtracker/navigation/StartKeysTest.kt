package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The tour is a shell overlay, so the start stack never grows beyond the deep-link rule. */
class StartKeysTest {

    @Test
    fun `a plain launch starts at home only`() {
        assertThat(startKeys(null).toList()).isEqualTo(listOf(Home))
    }

    @Test
    fun `a deep link sits above home`() {
        assertThat(startKeys("tvt://details?type=tv&id=1399").toList())
            .isEqualTo(listOf(Home, Details(mediaType = "tv", mediaId = 1399)))
    }
}
