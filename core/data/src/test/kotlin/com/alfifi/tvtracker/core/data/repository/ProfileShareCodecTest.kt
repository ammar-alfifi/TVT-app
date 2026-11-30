package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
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
        assertThat(decoded?.points).isEqualTo(150)
        assertThat(decoded?.level).isEqualTo("محترف")
        assertThat(decoded?.badgeIds).hasSize(5)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `decoding tolerates unknown fields`() {
        val json = """{"n":"A","p":5,"l":"مبتدئ","unexpected":true}"""
        val payload = Base64.UrlSafe.encode(json.encodeToByteArray())

        val decoded = ProfileShareCodec.decode(payload)

        assertThat(decoded?.name).isEqualTo("A")
        assertThat(decoded?.points).isEqualTo(5)
        assertThat(decoded?.badgeIds).isEmpty()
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

    private fun sampleShare() = ProfileShare(
        name = "أمّار",
        points = 145,
        level = "خبير",
        stats = ProfileStats(
            watched = 12,
            rated = 7,
            watchlist = 3,
            liked = 5,
            lists = 2,
            episodes = 44,
            badges = 9,
        ),
        badgeIds = listOf("watch_first_movie", "first_rating"),
    )
}
