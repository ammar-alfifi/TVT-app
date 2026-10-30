package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [WebWire] owns the exact bytes of every primitive the web's `localStorage` understands. Both
 * writers — [WebBackupWriter] from database rows and [WebBackupEncoder] from a decoded payload —
 * build on these, so the byte-exact expectations below are what keeps the two from drifting apart
 * and what keeps the web's `JSON.stringify` reading the app's output unchanged.
 */
class WebWireTest {

    // ---- arrayOfStrings ----

    @Test
    fun `arrayOfStrings writes the web's JSON string array`() {
        assertThat(WebWire.arrayOfStrings(emptyList())).isEqualTo("[]")
        assertThat(WebWire.arrayOfStrings(listOf("movie:603", "tv:1396")))
            .isEqualTo("""["movie:603","tv:1396"]""")
    }

    @Test
    fun `arrayOfStrings escapes backslashes and quotes like JSON stringify`() {
        // Input chars: a \ b " c
        val key = "a\\b\"c"

        assertThat(WebWire.arrayOfStrings(listOf(key)))
            .isEqualTo("[\"a\\\\b\\\"c\"]")
    }

    // ---- formatRating ----

    @Test
    fun `formatRating writes plain numbers, not doubles with a trailing zero`() {
        // The web's own input holds plain numbers; `9.0` would not match its comparisons.
        assertThat(WebWire.formatRating(9.0)).isEqualTo("9")
        assertThat(WebWire.formatRating(10.0)).isEqualTo("10")
        assertThat(WebWire.formatRating(0.0)).isEqualTo("0")
        assertThat(WebWire.formatRating(-2.0)).isEqualTo("-2")
        assertThat(WebWire.formatRating(8.5)).isEqualTo("8.5")
        assertThat(WebWire.formatRating(7.25)).isEqualTo("7.25")
    }

    // ---- personalJson ----

    @Test
    fun `personalJson writes the web's field order with its default shapes`() {
        val json = WebWire.personalJson(
            rating = null,
            reviewed = false,
            liked = false,
            review = null,
            watchedDate = null,
        )

        // A missing rating is `0.0`, a missing date is JSON null, a missing review is `""`.
        assertThat(json.toString())
            .isEqualTo("""{"rating":0.0,"reviewed":false,"liked":false,"review":"","watchedDate":null}""")
    }

    @Test
    fun `personalJson carries every value in the web's field order`() {
        val json = WebWire.personalJson(
            rating = 8.5,
            reviewed = true,
            liked = true,
            review = "ممتاز",
            watchedDate = 1_723_512_000_000L,
        )

        assertThat(json.toString()).isEqualTo(
            """{"rating":8.5,"reviewed":true,"liked":true,"review":"ممتاز","watchedDate":1723512000000}""",
        )
    }

    // ---- favoritePeopleJson ----

    @Test
    fun `favoritePeopleJson keeps the checked works and omits a missing portrait`() {
        val array = WebWire.favoritePeopleJson(
            listOf(
                WebFavoritePersonRow(
                    personId = 12L,
                    name = "علي",
                    profilePath = null,
                    lastCheckedWorkIds = "[1,2]",
                ),
            ),
        )

        assertThat(array.toString())
            .isEqualTo("""[{"id":12,"name":"علي","last_checked_work_ids":[1,2]}]""")
    }

    @Test
    fun `favoritePeopleJson falls back to an empty array for unreadable checked works`() {
        val array = WebWire.favoritePeopleJson(
            listOf(
                WebFavoritePersonRow(
                    personId = 1L,
                    name = "n",
                    profilePath = "/p.jpg",
                    lastCheckedWorkIds = "garbage",
                ),
            ),
        )

        assertThat(array.toString())
            .isEqualTo("""[{"id":1,"name":"n","profile_path":"/p.jpg","last_checked_work_ids":[]}]""")
    }

    // ---- subscriptionJson ----

    @Test
    fun `subscriptionJson omits fields the subscription never carried`() {
        val json = WebWire.subscriptionJson(
            mediaId = 76479L,
            mediaType = "tv",
            title = "Breaking Bad",
            posterPath = null,
            lastKnownSeason = null,
            lastKnownEpisode = null,
            lastAnnouncedSeason = null,
            subscribedAt = null,
            notifyNewSeason = true,
            notifyNewEpisodes = false,
        )

        // The web's `id` is a string; optional fields are absent, never null.
        assertThat(json.toString()).isEqualTo(
            "{\"id\":\"76479\",\"name\":\"Breaking Bad\",\"type\":\"tv\"," +
                "\"notify_new_season\":true,\"notify_new_episodes\":false}",
        )
    }

    @Test
    fun `subscriptionJson writes scan progress exactly as the web stores it`() {
        val json = WebWire.subscriptionJson(
            mediaId = 76479L,
            mediaType = "tv",
            title = "Breaking Bad",
            posterPath = "/p.jpg",
            lastKnownSeason = 5,
            lastKnownEpisode = "S5E8",
            lastAnnouncedSeason = 5,
            subscribedAt = "2025-08-13T10:30:00Z",
            notifyNewSeason = true,
            notifyNewEpisodes = true,
        )

        assertThat(json.toString()).isEqualTo(
            "{\"id\":\"76479\",\"name\":\"Breaking Bad\",\"type\":\"tv\",\"poster_path\":\"/p.jpg\"," +
                "\"last_known_season\":5,\"last_known_episode\":\"S5E8\",\"last_announced_season\":5," +
                "\"subscribed_at\":\"2025-08-13T10:30:00Z\",\"notify_new_season\":true," +
                "\"notify_new_episodes\":true}",
        )
    }
}
