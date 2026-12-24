package com.alfifi.tvtracker.navigation

import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeepLinkTest {

    @Test
    fun `an oversized share payload is refused instead of decoded`() {
        val huge = "A".repeat(300 * 1024)

        assertThat(deepLinkTarget("https://shownow.pages.dev/list?data=$huge")).isNull()
        assertThat(deepLinkTarget("tvt://profile?data=$huge")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/profile?data=$huge")).isNull()
    }

    @Test
    fun `parses the web details, person and snapshot links`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?id=278"))
            .isEqualTo(Details(mediaType = "movie", mediaId = 278))
        assertThat(deepLinkTarget("https://shownow.pages.dev/person?id=31"))
            .isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("https://shownow.pages.dev/profile?data=abc"))
            .isEqualTo(PublicProfile("abc"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/notifications")).isEqualTo(Notifications)
        assertThat(deepLinkTarget("https://shownow.pages.dev/settings")).isEqualTo(Settings)
        assertThat(deepLinkTarget("tvt://cloudAccount")).isEqualTo(CloudAccount)
    }

    @Test
    fun `old cloud profile links answer with the explicit legacy message`() {
        listOf(
            "https://shownow.pages.dev/?cloudProfile=ammar&token=t1",
            "https://shownow.pages.dev/profile.html?cloudProfile=a&token=b",
            "https://shownow.pages.dev/index.html?cloudProfile=a&token=b",
            "https://shownow.pages.dev/?cloudProfile=ammar",
            "https://shownow.pages.dev/?token=t1",
            "https://shownow.pages.dev/profile?cloudProfile=a&token=b",
            "tvt://profile?cloudProfile=a&token=b",
        ).forEach { uri ->
            assertThat(deepLinkOutcome(uri))
                .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.LEGACY_CLOUD_LINK))
        }
    }

    @Test
    fun `new share links carry a drive file id and token without a username`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/share?file=drive-file-1&token=t1"))
            .isEqualTo(PublicCloudProfile(fileId = "drive-file-1", token = "t1"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/share/?file=a&token=b"))
            .isEqualTo(PublicCloudProfile(fileId = "a", token = "b"))
        assertThat(deepLinkTarget("tvt://share?file=a&token=b"))
            .isEqualTo(PublicCloudProfile(fileId = "a", token = "b"))
    }

    @Test
    fun `a share link needs both halves`() {
        assertThat(deepLinkOutcome("https://shownow.pages.dev/share?file=a"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_SHARE))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/share?token=t1"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_SHARE))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/share"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/share?file=&token="))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED))
    }

    @Test
    fun `a snapshot list link no longer lands anywhere`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/list?data=eyJpZCI6ImFiYyJ9")).isNull()
    }

    @Test
    fun `still parses the legacy tvt links`() {
        assertThat(deepLinkTarget("tvt://details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkTarget("tvt://person?id=31")).isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("tvt://profile?data=abc")).isEqualTo(PublicProfile("abc"))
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
        assertThat(deepLinkOutcome("https://shownow.pages.dev/list.html?data=abc"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.LEGACY_LIST_LINK))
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
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse.html?type=anime"))
            .isEqualTo(BrowseGrid(kind = MediaKind.SERIES, animeOnly = true))
    }

    @Test
    fun `rejects unknown schemes, hosts and paths`() {
        assertThat(deepLinkTarget("https://example.com/details?id=1")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/browse?personId=1")).isNull()
        assertThat(deepLinkTarget("tvt://unknown?id=1")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?type=anime&id=1")).isNull()
    }

    @Test
    fun `a trailing slash and letter case never change the destination`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/details/?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/list.html/?data=abc"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.LEGACY_LIST_LINK))
        assertThat(deepLinkTarget("HTTPS://SHOWNow.Pages.Dev/Details?type=tv&id=1399"))
            .isEqualTo(Details(mediaType = "tv", mediaId = 1399))
    }

    @Test
    fun `the root path may arrive empty and person has an html spelling like every page`() {
        assertThat(deepLinkTarget("https://shownow.pages.dev/share?file=a&token=b"))
            .isEqualTo(PublicCloudProfile(fileId = "a", token = "b"))
        assertThat(deepLinkTarget("https://shownow.pages.dev/person.html?id=31"))
            .isEqualTo(PersonDetails(31))
        assertThat(deepLinkTarget("https://shownow.pages.dev/person.html/?id=31"))
            .isEqualTo(PersonDetails(31))
    }

    @Test
    fun `our broken links are invalid, foreign and homepage links are ignored`() {
        assertThat(deepLinkOutcome("https://shownow.pages.dev/?cloudProfile=ammar"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.LEGACY_CLOUD_LINK))
        assertThat(deepLinkOutcome("https://shownow.pages.dev/?token=t1"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.LEGACY_CLOUD_LINK))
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
        assertThat(deepLinkOutcome("not a uri at all maybe"))
            .isEqualTo(DeepLinkOutcome.Ignored)
    }

    @Test
    fun `an oversized link is invalid for its size, not silently ignored`() {
        val huge = "A".repeat(300 * 1024)

        assertThat(deepLinkOutcome("https://shownow.pages.dev/list?data=$huge"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.TOO_LARGE))
        assertThat(deepLinkOutcome("tvt://details?x=$huge"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.TOO_LARGE))
    }

    @Test
    fun `rejects a missing or malformed id`() {
        assertThat(deepLinkTarget("tvt://details?type=tv")).isNull()
        assertThat(deepLinkTarget("tvt://details?id=abc")).isNull()
        assertThat(deepLinkTarget("https://shownow.pages.dev/details?type=tv")).isNull()
        assertThat(deepLinkTarget(null)).isNull()
        assertThat(deepLinkOutcome("https://shownow.pages.dev/details?type=tv"))
            .isEqualTo(DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED))
    }
}
