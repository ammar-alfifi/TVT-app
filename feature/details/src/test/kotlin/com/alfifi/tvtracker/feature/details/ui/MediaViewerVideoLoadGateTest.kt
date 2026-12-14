package com.alfifi.tvtracker.feature.details.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaViewerVideoLoadGateTest {

    @Test
    fun `adjacent page that has not loaded does not load its embed`() {
        assertThat(
            shouldLoadVideoEmbed(isCurrentPage = false, alreadyLoadedKey = null, itemKey = "video-a"),
        ).isFalse()
    }

    @Test
    fun `current page that has not loaded loads its embed`() {
        assertThat(
            shouldLoadVideoEmbed(isCurrentPage = true, alreadyLoadedKey = null, itemKey = "video-a"),
        ).isTrue()
    }

    @Test
    fun `current page whose embed already loaded does not reload`() {
        assertThat(
            shouldLoadVideoEmbed(
                isCurrentPage = true,
                alreadyLoadedKey = "video-a",
                itemKey = "video-a",
            ),
        ).isFalse()
    }

    @Test
    fun `adjacent page whose embed already loaded does not reload`() {
        assertThat(
            shouldLoadVideoEmbed(
                isCurrentPage = false,
                alreadyLoadedKey = "video-a",
                itemKey = "video-a",
            ),
        ).isFalse()
    }

    @Test
    fun `current page with a different loaded key loads its own embed`() {
        assertThat(
            shouldLoadVideoEmbed(
                isCurrentPage = true,
                alreadyLoadedKey = "video-stale",
                itemKey = "video-a",
            ),
        ).isTrue()
    }
}
