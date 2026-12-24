package com.alfifi.tvtracker.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The exact strings here are a contract with three other places: the `https` intent-filter in
 * `AndroidManifest.xml`, the parser in `app/…/navigation/DeepLinks.kt`, and the pages of the web
 * build. A silent change breaks App Links verification, so the format is pinned.
 */
class AppLinksTest {

    @Test
    fun `details link carries the type and the id`() {
        assertThat(AppLinks.details(mediaType = "tv", mediaId = 1399))
            .isEqualTo("https://shownow.pages.dev/details?type=tv&id=1399")
        assertThat(AppLinks.details(mediaType = "movie", mediaId = 278))
            .isEqualTo("https://shownow.pages.dev/details?type=movie&id=278")
    }

    @Test
    fun `other links use the paths the web build serves`() {
        assertThat(AppLinks.person(31)).isEqualTo("https://shownow.pages.dev/person?id=31")
        assertThat(AppLinks.profile("abc")).isEqualTo("https://shownow.pages.dev/profile?data=abc")
        assertThat(AppLinks.notifications())
            .isEqualTo("https://shownow.pages.dev/notifications")
        assertThat(AppLinks.share("drive-file-1", "token 1"))
            .isEqualTo("https://shownow.pages.dev/share?file=drive-file-1&token=token%201")
    }
}
