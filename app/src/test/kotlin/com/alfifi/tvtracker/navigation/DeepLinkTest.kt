package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeepLinkTest {

    @Test
    fun `parses a details deep link with an explicit type`() {
        assertThat(deepLinkTarget("tvt://details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
    }

    @Test
    fun `defaults the details type to movie`() {
        assertThat(deepLinkTarget("tvt://details?id=278"))
            .isEqualTo(Details(mediaType = "movie", mediaId = 278))
    }

    @Test
    fun `parses a person deep link`() {
        assertThat(deepLinkTarget("tvt://person?id=31")).isEqualTo(PersonDetails(31))
    }

    @Test
    fun `parses a shared web list link`() {
        assertThat(deepLinkTarget("tvt://list?data=eyJpZCI6ImFiYyJ9"))
            .isEqualTo(SharedList("eyJpZCI6ImFiYyJ9"))
    }

    @Test
    fun `a list link without a payload is ignored`() {
        assertThat(deepLinkTarget("tvt://list")).isNull()
        assertThat(deepLinkTarget("tvt://list?data=")).isNull()
    }

    @Test
    fun `rejects unknown schemes and hosts`() {
        assertThat(deepLinkTarget("https://example.com/details?id=1")).isNull()
        assertThat(deepLinkTarget("tvt://unknown?id=1")).isNull()
    }

    @Test
    fun `rejects a missing or malformed id`() {
        assertThat(deepLinkTarget("tvt://details?type=tv")).isNull()
        assertThat(deepLinkTarget("tvt://details?id=abc")).isNull()
        assertThat(deepLinkTarget(null)).isNull()
    }
}
