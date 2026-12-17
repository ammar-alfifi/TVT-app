package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class ProfileShareCodecTest {

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `round trips a snapshot`() {
        val share = sampleShare()

        val decoded = ProfileShareCodec.decode(ProfileShareCodec.encode(share))

        assertThat(decoded).isEqualTo(share)
    }

    @Test
    fun `a dated snapshot round trips its creation time`() {
        val share = sampleShare().copy(createdAtMillis = 1_700_000_000_000L)

        val decoded = ProfileShareCodec.decode(ProfileShareCodec.encode(share))

        assertThat(decoded).isEqualTo(share)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a legacy payload without a date decodes with a zero creation time`() {
        // Links handed out before snapshots carried a date must keep opening.
        val payload = Base64.UrlSafe.encode(jsonFor("أمّار").encodeToByteArray())

        val decoded = ProfileShareCodec.decode(payload)

        assertThat(decoded?.createdAtMillis).isEqualTo(0L)
    }

    @Test
    fun `avatar and highlights round trip with the snapshot`() {
        val share = sampleShare().copy(
            imageUrl = "/avatar.jpg",
            highlights = listOf(
                SharedContentItem(
                    key = "movie:603",
                    title = "المصفوفة",
                    posterPath = "/f89.jpg",
                    year = 1999,
                    rating = 8.0,
                    review = "مراجعة قصيرة",
                    isLiked = true,
                ),
                SharedContentItem(
                    key = "tv:1396:s1:e1",
                    title = "الحلقة",
                    secondaryPosterPath = "/still2.jpg",
                    workTitle = "بوابة النجوم",
                ),
                SharedContentItem(key = "person:31", title = "توم هانكس"),
            ),
        )

        val decoded = ProfileShareCodec.decode(ProfileShareCodec.encode(share))

        assertThat(decoded).isEqualTo(share)
    }

    @Test
    fun `only a portable avatar travels in a snapshot link`() {
        // A picked picture downsized by the snapshot builder arrives as a bounded data
        // URI and round-trips; a local file path names the sender's device, never the
        // recipient's, so it is dropped. An owner-hosted https portrait (the web's
        // ImgBB form) travels as itself — the owner published the link with it.
        val dataUri = "data:image/jpeg;base64,AAAA"
        val decodedData = ProfileShareCodec.decode(
            ProfileShareCodec.encode(sampleShare().copy(imageUrl = dataUri)),
        )
        assertThat(decodedData?.imageUrl).isEqualTo(dataUri)

        val oversized = "data:image/jpeg;base64," + "A".repeat(MAX_SNAPSHOT_AVATAR_CHARS)
        val decodedOversized = ProfileShareCodec.decode(
            ProfileShareCodec.encode(sampleShare().copy(imageUrl = oversized)),
        )
        assertThat(decodedOversized?.imageUrl).isNull()

        listOf(
            "file:///data/user/0/avatar.jpg",
            "content://media/external/images/avatar",
            "//attacker.example/avatar.jpg",
            "http://insecure.example/avatar.jpg",
        ).forEach { hostile ->
            val decoded = ProfileShareCodec.decode(
                ProfileShareCodec.encode(sampleShare().copy(imageUrl = hostile)),
            )
            assertThat(decoded?.imageUrl).isNull()
        }

        val hosted = ProfileShareCodec.decode(
            ProfileShareCodec.encode(sampleShare().copy(imageUrl = "https://i.ibb.co/avatar.jpg")),
        )
        assertThat(hosted?.imageUrl).isEqualTo("https://i.ibb.co/avatar.jpg")
        // A TMDB CDN url is carried as the path it names.
        val cdn = ProfileShareCodec.decode(
            ProfileShareCodec.encode(
                sampleShare().copy(imageUrl = "https://image.tmdb.org/t/p/w185/avatar.jpg"),
            ),
        )
        assertThat(cdn?.imageUrl).isEqualTo("/avatar.jpg")
    }

    @Test
    fun `highlights are held to the key grammar, deduped and capped`() {
        val flooded = (1..40).map { id ->
            SharedContentItem(key = "movie:$id", title = "عمل $id", posterPath = "https://evil.example/p$id.jpg")
        } + listOf(
            SharedContentItem(key = "movie:abc", title = "تالف"),
            SharedContentItem(key = "movie:1", title = "مكرر", posterPath = "/dup.jpg"),
        )

        val decoded = ProfileShareCodec.decode(
            ProfileShareCodec.encode(sampleShare().copy(highlights = flooded)),
        )

        assertThat(decoded?.highlights).hasSize(24)
        assertThat(decoded?.highlights?.first()?.posterPath).isNull()
        // Ratings outside the app's 10-point scale never reach the card.
        val absurd = ProfileShareCodec.decode(
            ProfileShareCodec.encode(
                sampleShare().copy(
                    highlights = listOf(SharedContentItem(key = "movie:1", rating = 42.0)),
                ),
            ),
        )
        assertThat(absurd?.highlights?.single()?.rating).isNull()
        assertThat(decoded?.highlights?.map { it.key }).doesNotContain("movie:abc")
        assertThat(decoded?.highlights?.count { it.key == "movie:1" }).isEqualTo(1)
    }

    @Test
    fun `link carries the web prefix`() {
        assertThat(ProfileShareCodec.encode(sampleShare()))
            .startsWith("https://shownow.pages.dev/profile?data=")
    }

    @Test
    fun `decoding accepts a bare payload`() {
        val payload = ProfileShareCodec.encode(sampleShare()).substringAfter("data=")

        assertThat(ProfileShareCodec.decode(payload)).isEqualTo(sampleShare())
    }

    @Test
    fun `the payload stays URL safe`() {
        val payload = ProfileShareCodec.encode(sampleShare()).substringAfter("data=")

        assertThat(payload).matches("[A-Za-z0-9_-]+")
    }

    @Test
    fun `encoded links never carry padding`() {
        // Vary the name length so every remainder mod 3 is exercised.
        (0..8).forEach { size ->
            val link = ProfileShareCodec.encode(sampleShare().copy(name = "A".repeat(size)))

            assertThat(link.substringAfter("data=")).doesNotContain("=")
        }
    }

    @Test
    fun `decodes a padded payload`() {
        val unpadded = ProfileShareCodec.encode(sampleShare()).substringAfter("data=")
        val padding = (4 - unpadded.length % 4) % 4

        assertThat(ProfileShareCodec.decode(unpadded + "=".repeat(padding))).isEqualTo(sampleShare())
    }

    @Test
    fun `decodes an externally produced unpadded payload`() {
        // Produced by Python/web (`base64.urlsafe_b64encode(...).rstrip('=')`), not by this codec:
        // the length is not a multiple of 4, so a padding-strict decoder would reject it.
        val payload = "eyJuIjoi2KPZhdmR2KfYsSIsInAiOjE1MCwibCI6ItmF2K3Yqtix2YEiLCJ3IjoxMiwiciI6NywicSI6Mywi" +
            "ayI6NSwicyI6MiwiZSI6NDQsImciOjksImIiOlsid2F0Y2hfZmlyc3RfbW92aWUiLCJ3YXRjaF8xMDBfbW92" +
            "aWVzIiwiZmlyc3RfcmF0aW5nIiwiZmlyc3RfbGlzdCIsImNsb3VkX3N5bmMiXX0"

        val decoded = ProfileShareCodec.decode(payload)

        assertThat(decoded?.name).isEqualTo("أمّار")
        // The wire claimed 150 points at «محترف»; the codec derives both from the badge list
        // (10 + 100 + 10 + 15 + 50), so the hero can never disagree with the grid below it.
        assertThat(decoded?.points).isEqualTo(185)
        assertThat(decoded?.level).isEqualTo("pro")
        assertThat(decoded?.badgeIds).hasSize(5)
        assertThat(decoded?.stats?.badges).isEqualTo(5)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `decoding tolerates unknown fields`() {
        val json = """{"n":"A","p":5,"l":"مبتدئ","unexpected":true}"""
        val payload = Base64.UrlSafe.encode(json.encodeToByteArray())

        val decoded = ProfileShareCodec.decode(payload)

        assertThat(decoded?.name).isEqualTo("A")
        // Points are derived from the badge list, which this payload does not carry — the
        // wire's claimed 5 is not trusted.
        assertThat(decoded?.points).isEqualTo(0)
        assertThat(decoded?.level).isEqualTo("beginner")
        assertThat(decoded?.badgeIds).isEmpty()
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a crafted payload cannot invent points, badges or negative counters`() {
        val json = """{"n":"X","p":999999,"l":"legend","w":-5,"r":-1,"q":-1,"k":-1,""" +
            """"s":-1,"e":-1,"g":999,"b":["watch_100_movies","watch_100_movies"," cloud_sync ","nope",""]}"""
        val payload = Base64.UrlSafe.encode(json.encodeToByteArray())

        val decoded = ProfileShareCodec.decode(payload)

        assertThat(decoded?.points).isEqualTo(150)
        assertThat(decoded?.level).isEqualTo("pro")
        assertThat(decoded?.badgeIds).containsExactly("watch_100_movies", "cloud_sync").inOrder()
        assertThat(decoded?.stats?.badges).isEqualTo(2)
        assertThat(decoded?.stats?.watched).isEqualTo(0)
        assertThat(decoded?.stats?.rated).isEqualTo(0)
        assertThat(decoded?.stats?.episodes).isEqualTo(0)
    }

    @Test
    fun `encoding derives points and level instead of trusting the snapshot`() {
        val lying = sampleShare().copy(points = 9_999, level = "legend")

        val decoded = ProfileShareCodec.decode(ProfileShareCodec.encode(lying))

        assertThat(decoded?.points).isEqualTo(145)
        assertThat(decoded?.level).isEqualTo("expert")
    }

    @Test
    fun `an otherwise valid but oversized payload is refused by size before decoding`() {
        // The codec guards itself, so a snapshot padded past the share ceiling cannot round-trip
        // even though the same payload at a legal size decodes fine (see the cases above).
        val huge = ProfileShareCodec.encode(sampleShare().copy(name = "x".repeat(300 * 1024)))

        assertThat(ProfileShareCodec.decode(huge)).isNull()
    }

    @Test
    fun `malformed payloads decode to null`() {
        assertThat(ProfileShareCodec.decode("")).isNull()
        assertThat(ProfileShareCodec.decode("   ")).isNull()
        assertThat(ProfileShareCodec.decode("not-base64!!")).isNull()
        assertThat(ProfileShareCodec.decode("tvt://profile?data=")).isNull()
        assertThat(ProfileShareCodec.decode("tvt://profile?data=***")).isNull()
    }

    /**
     * The web's `toBase64Unicode` writes the standard alphabet, whose `+`/`/` a URL-safe decoder
     * rejects. Before this, a web-produced link opened as «رابط غير صالح».
     */
    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `decodes a standard-alphabet payload`() {
        // A few names are tried so the encoded text is certain to contain `+` or `/`, which is the
        // whole point of the case: those two characters do not exist in the URL-safe alphabet.
        val candidates = (1..6).map { size -> "~ßÿ".repeat(size) }
        val encoded = candidates
            .map { name -> name to Base64.Default.encode(jsonFor(name).encodeToByteArray()) }
            .firstOrNull { (_, payload) -> payload.contains('+') || payload.contains('/') }
            ?: error("no standard-alphabet payload produced the characters under test")

        // The mechanism behind the old failure: the URL-safe decoder rejects the standard alphabet.
        assertThat(
            runCatching {
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(encoded.second)
            }.isSuccess,
        ).isFalse()
        assertThat(ProfileShareCodec.decode(encoded.second)?.name).isEqualTo(encoded.first)
    }

    @Test
    fun `decodes a percent-encoded payload with a trailing query parameter`() {
        val encoded = Base64.UrlSafe.encode(jsonFor("أمّار").encodeToByteArray())
        val inUrl = encoded.replace("=", "%3D")

        val decoded = ProfileShareCodec.decode(
            "https://shownow.pages.dev/profile?data=$inUrl&x=1",
        )

        assertThat(decoded?.name).isEqualTo("أمّار")
    }

    private fun jsonFor(name: String): String = """{"n":"$name","p":150,"l":"محترف"}"""

    // A canonical snapshot: points and level are what the badge list earns
    // (100 + 15 + 15 + 15 = 145 → expert) and the badge counter is the list's size, so the
    // fixture round-trips through the codec's normalization unchanged.
    private fun sampleShare() = ProfileShare(
        name = "أمّار",
        points = 145,
        level = "expert",
        stats = ProfileStats(
            watched = 12,
            rated = 7,
            watchlist = 3,
            liked = 5,
            lists = 2,
            episodes = 44,
            badges = 4,
        ),
        badgeIds = listOf("watch_100_movies", "harsh_critic", "first_list", "favorite_actor"),
    )
}
