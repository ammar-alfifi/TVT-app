package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.util.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.io.encoding.Base64 as KotlinBase64

/**
 * The payload contract, proven against golden files captured in the web's own storage shape.
 *
 * Each fixture is decoded, re-encoded and decoded again. The second decode must be identical to the
 * first — that is what a restore followed by a backup does to a real user's account — and encoding
 * the second decode must reproduce the same bytes, so a repeated sync cannot drift.
 */
class WebPayloadCodecTest {

    private val fixtures = listOf(
        "full",
        "register_init",
        "legacy_lists",
        "empty",
        "folders",
        "settings_only",
    )

    @Test
    fun `every fixture survives a decode, encode, decode cycle`() {
        fixtures.forEach { name ->
            val first = decode(name)
            val encoded = WebBackupEncoder.encode(first)
            val second = decodeBody(encoded, name)

            withMessage(name) {
                assertThat(second.lists).isEqualTo(first.lists)
                assertThat(second.folders).isEqualTo(first.folders)
                assertThat(second.listPersonal).isEqualTo(first.listPersonal)
                assertThat(second.globalPersonal).isEqualTo(first.globalPersonal)
                assertThat(second.images).isEqualTo(first.images)
                assertThat(second.titlePersonal).isEqualTo(first.titlePersonal)
                assertThat(second.favoritePeople).isEqualTo(first.favoritePeople)
                assertThat(second.subscriptions).isEqualTo(first.subscriptions)
                assertThat(second.ratingScale).isEqualTo(first.ratingScale)
                assertThat(second.raw).isEqualTo(first.raw)
            }
        }
    }

    @Test
    fun `encoding is idempotent`() {
        fixtures.forEach { name ->
            val encoded = WebBackupEncoder.encode(decode(name))
            val twice = WebBackupEncoder.encode(decodeBody(encoded, name))
            withMessage(name) { assertThat(twice).isEqualTo(encoded) }
        }
    }

    @Test
    fun `keys the app does not model travel untouched`() {
        val backup = decode("full")
        val encoded = decodeBody(WebBackupEncoder.encode(backup), "full")

        listOf("theme", "unlocked_badges", "cloud_username", "cloud_profile_image", "_profile")
            .forEach { key ->
                assertThat(encoded.raw).containsKey(key)
                assertThat(encoded.raw[key]).isEqualTo(backup.raw[key])
            }
        // `telegram_sync_code` never enters a payload, and the web's own exclusions are not even
        // decoded as data: they stay raw and are written back verbatim rather than interpreted.
        assertThat(encoded.raw).doesNotContainKey("customTabs")
        assertThat(encoded.raw).doesNotContainKey("personalRating_l1_movie:603")
    }

    @Test
    fun `keys the web refuses to upload never leave the device`() {
        val payload = buildJsonObject {
            put("customTabs", "[]")
            put("theme", "dark")
            put("telegram_sync_code", "175999")
            put("movie_details_603", "{}")
            put("omdb_27205", "{}")
            put("cached_trending", "[]")
            put("badges_last_check", "175999")
            put("cloud_username", "ammar")
        }
        val merged = requireNotNull(
            WebPayloadSupport.merge(
                payload.toString(),
                mapOf("telegram_sync_code" to JsonPrimitive("2"), "cloud_password_hash" to JsonPrimitive("h")),
            ),
        )
        val encoded = decodeBody(merged, "merged")

        listOf(
            "telegram_sync_code",
            "movie_details_603",
            "omdb_27205",
            "cached_trending",
            "badges_last_check",
        ).forEach { key -> assertThat(encoded.raw).doesNotContainKey(key) }
        assertThat(encoded.raw).containsKey("cloud_username")
        assertThat(encoded.raw).containsKey("cloud_password_hash")
    }

    @Test
    fun `a legacy list without a uuid keeps its items`() {
        val backup = decode("legacy_lists")

        assertThat(backup.lists.map { it.sourceId }).containsExactly("legacy-0", "legacy-1").inOrder()
        assertThat(backup.lists.first().itemKeys).containsExactly("movie:603", "movie:27205").inOrder()
        assertThat(backup.ratingScale).isEqualTo(5)
        assertThat(backup.listPersonal).containsKey("legacy-0|movie:603")
    }

    @Test
    fun `a share link is not a backup and carries no raw keys`() {
        val payload = buildJsonObject {
            put("id", "l9")
            put("name", "مشتركة")
            put("viewType", "cards")
            put("items", JsonArray(listOf(JsonPrimitive("movie:603"))))
            put(
                "extraData",
                buildJsonObject {
                    put("personalRating_l9_movie:603", """{"rating":7}""")
                },
            )
        }
        val link = "data=" + Base64.getEncoder()
            .encodeToString(payload.toString().toByteArray(Charsets.UTF_8))

        val share = WebBackupReader.readShareLink(link)

        assertThat(share).isNotNull()
        assertThat(share!!.lists.single().itemKeys).containsExactly("movie:603")
        assertThat(share.raw).isEmpty()
    }

    @Test
    @OptIn(ExperimentalEncodingApi::class)
    fun `a url-safe unpadded share link decodes like the standard form`() {
        val payload = buildJsonObject {
            put("name", "مشتركة")
            put("items", JsonArray(listOf(JsonPrimitive("movie:603"), JsonPrimitive("person:31"))))
        }
        val urlSafe = KotlinBase64.UrlSafe.withPadding(KotlinBase64.PaddingOption.ABSENT)
            .encode(payload.toString().toByteArray(Charsets.UTF_8))
        val standard = Base64.getEncoder().encodeToString(payload.toString().toByteArray(Charsets.UTF_8))

        val fromUrlSafe = WebBackupReader.readShareLink("data=$urlSafe")
        val fromStandard = WebBackupReader.readShareLink("data=$standard")

        assertThat(fromUrlSafe?.lists?.single()?.itemKeys)
            .containsExactly("movie:603", "person:31").inOrder()
        assertThat(fromStandard?.lists?.single()?.itemKeys)
            .containsExactly("movie:603", "person:31").inOrder()
    }

    private fun decode(name: String): WebBackup = decodeBody(fixture(name), name)

    private fun decodeBody(body: String, name: String): WebBackup =
        requireNotNull(WebBackupReader.readBackupObject(body)) { "fixture $name did not decode" }

    private fun fixture(name: String): String = requireNotNull(
        javaClass.getResourceAsStream("/web_backup/$name.json"),
    ) { "missing fixture $name" }.bufferedReader().use { it.readText() }

    private fun withMessage(name: String, block: () -> Unit) = try {
        block()
    } catch (failure: AssertionError) {
        throw AssertionError("fixture: $name — ${failure.message}", failure)
    }
}
