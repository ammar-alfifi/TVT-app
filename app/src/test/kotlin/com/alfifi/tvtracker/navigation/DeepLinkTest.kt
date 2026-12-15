package com.alfifi.tvtracker.navigation

import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeepLinkTest {

    @Test
    fun `an oversized share payload is refused instead of decoded`() {
        // BUG-10: the payload lives in the URL, so a hostile link must be rejected by size first.
        val huge = "A".repeat(300 * 1024)

        assertThat(deepLinkTarget("https://shownow.pages.dev/list?data=$huge")).isNull()
        assertThat(deepLinkTarget("tvt://profile?data=$huge")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/profile?data=$huge")).isNull()
    }

    @Test
    fun `parses a web details link`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
    }

    @Test
    fun `defaults the web details type to movie`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?id=278"))
            .isEqualTo(Details(mediaType = "movie", mediaId = 278))
    }

    @Test
    fun `parses a web person link`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/person?id=31"))
            .isEqualTo(PersonDetails(31))
    }

    @Test
    fun `parses a web shared profile link`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/profile?data=abc"))
            .isEqualTo(PublicProfile("abc"))
    }

    @Test
    fun `parses a web list link`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/list?data=eyJpZCI6ImFiYyJ9"))
            .isEqualTo(SharedList("eyJpZCI6ImFiYyJ9"))
    }

    @Test
    fun `parses a web notifications link`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/notifications")).isEqualTo(Notifications)
    }

    @Test
    fun `still parses the legacy tvt links`() {
        assertThat(deepLinkTarget("tvt://details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkTarget("tvt://person?id=31")).isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("tvt://profile?data=abc")).isEqualTo(PublicProfile("abc"))
        assertThat(deepLinkTarget("tvt://list?data=abc")).isEqualTo(SharedList("abc"))
        assertThat(deepLinkTarget("tvt://notifications")).isEqualTo(Notifications)
    }

    @Test
    fun `a list link without a payload is ignored`() {
        assertThat(deepLinkTarget("tvt://list")).isNull()
        assertThat(deepLinkTarget("tvt://list?data=")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/list")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/list?data=")).isNull()
    }

    @Test
    fun `parses the web build's own link forms`() {
        assertThat(
            deepLinkTarget(
                "https://shownow.pages.dev/details.html?type=episode&seriesId=1399&season=1&episode=2",
            ),
        ).isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkTarget("https://shownow.pages.dev/details.html?id=278&type=movie"))
            .isEqualTo(Details(mediaType = "movie", mediaId = 278))
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse.html?type=movie&actorId=31"))
            .isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("https://shownow.pages.dev/list.html?data=abc"))
            .isEqualTo(SharedList("abc"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/notifications.html"))
            .isEqualTo(Notifications)
        assertThat(deepLinkTarget("https://shownow.pages.dev/settings.html#notifications-settings"))
            .isEqualTo(Settings)
    }

    @Test
    fun `web-only pages open the closest screen`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/list.html?list=custom-3"))
            .isEqualTo(Library)
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse.html?type=movie"))
            .isEqualTo(BrowseGrid(kind = MediaKind.MOVIE))
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse.html?type=tv"))
            .isEqualTo(BrowseGrid(kind = MediaKind.SERIES))
    }

    @Test
    fun `cloud profile links open the shared cloud profile in the app`() {
        // The app's own form lives at the root; the web build writes profile.html/index.html.
        assertThat(deepLinkTarget("https://shownow.pages.dev/?cloudProfile=ammar&token=t1"))
            .isEqualTo(PublicCloudProfile(username = "ammar", token = "t1"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/profile.html?cloudProfile=a&token=b"))
            .isEqualTo(PublicCloudProfile(username = "a", token = "b"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/index.html?cloudProfile=a&token=b"))
            .isEqualTo(PublicCloudProfile(username = "a", token = "b"))
        assertThat(deepLinkTarget("tvt://profile?cloudProfile=a&token=b"))
            .isEqualTo(PublicCloudProfile(username = "a", token = "b"))
    }

    @Test
    fun `a cloud profile link needs both halves and decodes the account name`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/?cloudProfile=ammar")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/?token=t1")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/")).isNull()
        // Arabic account names arrive percent-encoded from both clients.
        assertThat(
            deepLinkTarget("https://shownow.pages.dev/?cloudProfile=%D8%B9%D9%85%D8%A7%D8%B1&token=t1"),
        ).isEqualTo(PublicCloudProfile(username = "عمار", token = "t1"))
    }

    @Test
    fun `rejects unknown schemes, hosts and paths`() {
        assertThat(deepLinkTarget("https://example.com/details?id=1")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse?personId=1")).isNull()
        assertThat(deepLinkTarget("tvt://unknown?id=1")).isNull()
    }

    @Test
    fun `a trailing slash and letter case never change the destination`() {
        // Links copied through chat apps arrive rewritten: a slash at the end, a shouty scheme.
        assertThat(deepLinkTarget("https://shownow.pages.dev/details/?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkTarget("https://shownow.pages.dev/list.html/?data=abc"))
            .isEqualTo(SharedList("abc"))
        assertThat(deepLinkTarget("HTTPS://SHOWNow.Pages.Dev/Details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
    }

    @Test
    fun `the root path may arrive empty and person has an html spelling like every page`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev?cloudProfile=a&token=b"))
            .isEqualTo(PublicCloudProfile(username = "a", token = "b"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/person.html?id=31"))
            .isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("https://shownow.pages.dev/person.html/?id=31"))
            .isEqualTo(PersonDetails(31))
    }

    @Test
    fun `our broken links are invalid, foreign and homepage links are ignored`() {
        // The shell answers Invalid with a message and Ignored with silence, so the two must
        // never be conflated: a bare homepage is a legitimate page, a half cloud link is not.
        assertThat(deepLinkOutcome("https://shownow.pages.dev/?cloudProfile=ammar"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_CLOUD_PROFILE))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/?token=t1"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_CLOUD_PROFILE))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/"))
            .isEqualTo(DeepLinkOutcome.Ignored)
        assertThat(deepLinkOutcome("https://shownow.pages.dev/index.html"))
            .isEqualTo(DeepLinkOutcome.Ignored)
        assertThat(deepLinkOutcome("https://example.com/details?id=1"))
            .isEqualTo(DeepLinkOutcome.Ignored)
        assertThat(deepLinkOutcome(null)).isEqualTo(DeepLinkOutcome.Ignored)
        assertThat(deepLinkOutcome("https://shownow.pages.dev/details?type=anime&id=1"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/list?data="))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED))
    }

    @Test
    fun `an oversized link is invalid for its size, not silently ignored`() {
        val huge = "A".repeat(300 * 1024)

        assertThat(deepLinkOutcome("https://shownow.pages.dev/list?data=$huge"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.TOO_LARGE))
    }

    @Test
    fun `rejects a missing or malformed id`() {
        assertThat(deepLinkTarget("tvt://details?type=tv")).isNull()
        assertThat(deepLinkTarget("tvt://details?id=abc")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?type=tv")).isNull()
        assertThat(deepLinkTarget(null)).isNull()
    }
}
