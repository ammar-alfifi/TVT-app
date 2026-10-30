package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * The transport-facing helpers of [WebPayloadSupport] that the codec tests do not reach:
 * the verbatim-raw view, the web's two upload gates, the `_profile` shape and the guard branches
 * of [WebPayloadSupport.merge] / [WebPayloadSupport.carryOver] on unreadable input.
 * (`carryOver`'s happy paths live in `WebPayloadCarryOverTest`.)
 */
class WebPayloadSupportTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun quoted(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"") + "\""

    private fun value(payload: String, key: String): String =
        json.parseToJsonElement(payload).jsonObject.getValue(key).jsonPrimitive.content

    // ---- rawOf ----

    @Test
    fun `rawOf keeps exactly the keys the codec does not model`() {
        val payload = """{"customTabs":"[]","theme":"dark","_profile":{"username":"u"}}"""

        val raw = WebPayloadSupport.rawOf(payload)

        assertThat(raw.keys).containsExactly("theme", "_profile")
        assertThat(raw.getValue("theme").toString()).isEqualTo("\"dark\"")
    }

    @Test
    fun `rawOf of an unreadable payload is empty`() {
        assertThat(WebPayloadSupport.rawOf("not-json")).isEmpty()
        assertThat(WebPayloadSupport.rawOf("")).isEmpty()
    }

    // ---- isUploadable ----

    @Test
    fun `isUploadable enforces the web's minimum length even for a restorable payload`() {
        val padding = 27 // `{"mlate":"[]","pad":"…27…"} ` is exactly MIN_PAYLOAD_LENGTH long.
        val atLimit = """{"mlate":"[]","pad":"${"x".repeat(padding)}"}"""
        assertThat(atLimit).hasLength(WebPayloadRules.MIN_PAYLOAD_LENGTH)
        val belowLimit = """{"mlate":"[]","pad":"${"x".repeat(padding - 1)}"}"""

        assertThat(WebPayloadSupport.isUploadable(atLimit)).isTrue()
        assertThat(WebPayloadSupport.isUploadable(belowLimit)).isFalse()
    }

    @Test
    fun `isUploadable refuses a preferences-only payload`() {
        val payload = """{"theme":"dark","animationsEnabled":true,"personalRatingScale":"10"}"""

        assertThat(payload.length).isAtLeast(WebPayloadRules.MIN_PAYLOAD_LENGTH)
        assertThat(WebPayloadSupport.isUploadable(payload)).isFalse()
    }

    @Test
    fun `isUploadable accepts a long payload with something to restore`() {
        val payload = """{"customTabs":"[]","theme":"dark","animationsEnabled":false}"""

        assertThat(WebPayloadSupport.isUploadable(payload)).isTrue()
    }

    @Test
    fun `isUploadable refuses text that is not a backup object`() {
        assertThat(WebPayloadSupport.isUploadable("x".repeat(60))).isFalse()
    }

    // ---- profile ----

    @Test
    fun `profile writes the shape the web appends to every backup`() {
        val withoutImage = WebPayloadSupport.profile(
            username = "sara",
            passwordHash = "hash123",
            profileImage = null,
            updatedAt = "2025-08-13T10:30:00Z",
        )

        // A missing avatar is the empty string, never absent and never null.
        assertThat(withoutImage.toString()).isEqualTo(
            "{\"username\":\"sara\",\"passwordHash\":\"hash123\"," +
                "\"profileImage\":\"\",\"updatedAt\":\"2025-08-13T10:30:00Z\"}",
        )

        val withImage = WebPayloadSupport.profile(
            username = "sara",
            passwordHash = "hash123",
            profileImage = "data:image/png;base64,AA",
            updatedAt = "2025-08-13T10:30:00Z",
        )
        assertThat(value(withImage.toString(), "profileImage")).isEqualTo("data:image/png;base64,AA")
    }

    // ---- merge ----

    @Test
    fun `merge returns null when the payload is not a readable backup`() {
        assertThat(WebPayloadSupport.merge("not-json", emptyMap())).isNull()
    }

    @Test
    fun `merge lets the caller's scale replace the payload's own`() {
        val payload = """{"customTabs":"[]","personalRatingScale":"10"}"""

        val merged = requireNotNull(
            WebPayloadSupport.merge(
                payload,
                mapOf(WebPayloadRules.KEY_INDEX_SCALE to JsonPrimitive("5")),
            ),
        )

        assertThat(value(merged, WebPayloadRules.KEY_INDEX_SCALE)).isEqualTo("5")
    }

    @Test
    fun `merge keeps the payload's scale when the caller's value is not a number`() {
        val payload = """{"customTabs":"[]","personalRatingScale":"10"}"""

        val merged = requireNotNull(
            WebPayloadSupport.merge(
                payload,
                mapOf(WebPayloadRules.KEY_INDEX_SCALE to JsonPrimitive("not-a-number")),
            ),
        )

        assertThat(value(merged, WebPayloadRules.KEY_INDEX_SCALE)).isEqualTo("10")
    }

    @Test
    fun `merge ignores a modelled key the caller passes as extra`() {
        // `mlate` is rebuilt from the decoded backup; a caller's value must not shadow the
        // payload's own watchlist by travelling as a raw key.
        val payload = """{"customTabs":"[]","mlate":"[\"1\"]"}"""

        val merged = requireNotNull(
            WebPayloadSupport.merge(payload, mapOf(WebPayloadRules.KEY_WATCHLIST_MOVIES to JsonPrimitive("[\"9\"]"))),
        )

        assertThat(value(merged, WebPayloadRules.KEY_WATCHLIST_MOVIES)).isEqualTo("[\"1\"]")
    }

    // ---- carryOver guards (happy paths live in WebPayloadCarryOverTest) ----

    @Test
    fun `carryOver returns the current payload untouched when it is unreadable`() {
        val previous = """{"moviePoster_603":"old.png"}"""

        assertThat(WebPayloadSupport.carryOver("not-json", previous)).isEqualTo("not-json")
    }

    @Test
    fun `carryOver returns the current payload untouched when the previous one is blank`() {
        val current = """{"customTabs":"[]"}"""

        assertThat(WebPayloadSupport.carryOver(current, "   ")).isEqualTo(current)
    }

    @Test
    fun `carryOver skips unreadable tabs but still carries posters`() {
        val current = """{"customTabs":"oops","listPoster_l1_movie:603":"new"}"""
        val previousTabs = """[{"id":"l1","type":"list","tabName":"old"}]"""
        val previous = """{"customTabs":${quoted(previousTabs)},"moviePoster_603":"old"}"""

        val merged = requireNotNull(WebPayloadSupport.carryOver(current, previous))

        assertThat(value(merged, "customTabs")).isEqualTo("oops")
        assertThat(value(merged, "moviePoster_603")).isEqualTo("old")
    }

    @Test
    fun `carryOver keeps the current subscriptions value when it is not an object`() {
        val current = """{"customTabs":"[]","notification_subscriptions":"[]"}"""
        val previous = """{"notification_subscriptions":"[]"}"""

        val merged = requireNotNull(WebPayloadSupport.carryOver(current, previous))

        assertThat(value(merged, "notification_subscriptions")).isEqualTo("[]")
    }
}
