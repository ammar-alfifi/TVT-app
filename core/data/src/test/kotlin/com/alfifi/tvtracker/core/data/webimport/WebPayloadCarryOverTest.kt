package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test
import java.time.Instant

/** The fields a restore must not erase on the next upload (web-only columns, posters, scan state). */
class WebPayloadCarryOverTest {

    @Test
    fun `web-only list flags and scan progress survive an app backup`() {
        val previous = fixture("full")
        val current = appLike(previous).toString()

        val merged = Json.parseToJsonElement(
            requireNotNull(WebPayloadSupport.carryOver(current, previous.toString())),
        ).jsonObject

        val tabs = merged.getValue("customTabs").jsonPrimitive.content
            .let { Json.parseToJsonElement(it).jsonArray.map { tab -> tab.jsonObject } }
        val films = tabs.single { it.string("id") == "l1" }
        val series = tabs.single { it.string("id") == "l2" }

        // Unsupported by the app: carried from the restored document.
        assertThat(films.getValue("details").jsonObject).containsEntry("poster", JsonPrimitive(true))
        assertThat(films.getValue("details").jsonObject).containsEntry("year", JsonPrimitive(true))
        assertThat(series.getValue("details").jsonObject).containsEntry("subtitle", JsonPrimitive(true))
        // Supported by the app: the current (cleared) flag wins, not the stale one.
        assertThat(films.getValue("details").jsonObject).doesNotContainKey("rating")
        // The name the user changed in the app wins.
        assertThat(films.string("tabName")).isEqualTo("أفلامي المعدلة")

        // Posters the app never rewrites are carried back verbatim.
        listOf(
            "moviePoster_603",
            "seriesPoster_1396",
            "characterPoster_287:1396:tv",
            "listSecondaryPoster_l1_movie:603",
            "customSecondaryPoster_tv:1396",
            "listPoster_shared_tv:1396",
        ).forEach { key -> assertThat(merged).containsKey(key) }

        // The app-managed list poster is not resurrected when the app removed it.
        assertThat(merged).doesNotContainKey("listPoster_l1_movie:603")

        val subscriptions = merged.getValue("notification_subscriptions").jsonPrimitive.content
            .let { Json.parseToJsonElement(it).jsonObject }
        val show = subscriptions.getValue("tv_1396").jsonObject
        assertThat(show).containsEntry("last_known_season", JsonPrimitive(5))
        assertThat(show).containsEntry("last_known_episode", JsonPrimitive("S5E16"))
        assertThat(show).containsEntry("last_announced_season", JsonPrimitive(5))
        // Numeric web id and the current timestamp/notify flags win over the previous document.
        assertThat(show.getValue("id")).isEqualTo(JsonPrimitive(1396))
        assertThat(show.getValue("subscribed_at")).isEqualTo(JsonPrimitive("2026-06-01T00:00:00Z"))
        assertThat(show.getValue("notify_new_episodes")).isEqualTo(JsonPrimitive(false))
        // A removed subscription is not resurrected, and its null poster is kept for a live one.
        assertThat(subscriptions).doesNotContainKey("movie_603")

        // Every value the web stores is text; `_profile` is the one object it reads separately.
        merged.forEach { (key, value) ->
            if (key != "_profile") {
                assertThat(value).isInstanceOf(JsonPrimitive::class.java)
                assertThat((value as JsonPrimitive).isString).isTrue()
            }
        }
        assertThat(merged.getValue("_profile").jsonObject.string("username")).isEqualTo("current")
    }

    @Test
    fun `an unreadable previous payload leaves the current one untouched`() {
        val current = """{"theme":"dark","customTabs":"[]"}"""

        assertThat(WebPayloadSupport.carryOver(current, "not json")).isEqualTo(current)
        assertThat(WebPayloadSupport.carryOver(current, null)).isEqualTo(current)
    }

    @Test
    fun `cloud profile reads only the web avatar`() {
        val profile = WebPayloadSupport.cloudProfile(
            """
            {
              "cloud_username": "عمار",
              "cloud_profile_image": "https://i.ibb.co/avatar.jpg",
              "profile_cover": "data:image/jpeg;base64,AAAA",
              "_profile": {"username": "عمار", "profileImage": "https://i.ibb.co/avatar.jpg"}
            }
            """.trimIndent(),
        )

        assertThat(profile).isNotNull()
        assertThat(profile!!.imageUrl).isEqualTo("https://i.ibb.co/avatar.jpg")
    }

    @Test
    fun `an explicit blank cloud avatar is a clear tombstone`() {
        val profile = WebPayloadSupport.cloudProfile(
            """{"_profile":{"username":"عمار","profileImage":""}}""",
        )

        assertThat(profile).isNotNull()
        assertThat(profile!!.imageUrl).isNull()
    }

    @Test
    fun `a name or cover alone is not an app profile header`() {
        assertThat(
            WebPayloadSupport.cloudProfile("""{"cloud_username":"عمار"}"""),
        ).isNull()
        assertThat(
            WebPayloadSupport.cloudProfile("""{"profile_cover":"data:image/jpeg;base64,AAAA"}"""),
        ).isNull()
    }

    @Test
    fun `a subscription timestamp keeps its time instead of snapping to local midnight`() {
        assertThat(WebDates.parseInstant("2026-01-02T03:04:05.000Z"))
            .isEqualTo(Instant.parse("2026-01-02T03:04:05.000Z").toEpochMilli())
        assertThat(WebDates.parseInstant("2026-01-02"))
            .isEqualTo(WebDates.parseDay("2026-01-02"))
        assertThat(WebDates.parseInstant("garbage")).isNull()
    }

    /** The app's export: list flags it cannot model removed, posters gone, scan progress dropped. */
    private fun appLike(previous: JsonObject): JsonObject {
        val root = previous.toMutableMap()
        val tabs = previous.getValue("customTabs").jsonPrimitive.content
            .let { Json.parseToJsonElement(it).jsonArray }
            .map { element ->
                val tab = element.jsonObject
                when (tab.string("id")) {
                    "l1" -> JsonObject(
                        tab + mapOf(
                            "tabName" to JsonPrimitive("أفلامي المعدلة"),
                            "details" to JsonObject(mapOf("title" to JsonPrimitive(true))),
                        ),
                    )

                    "l2" -> JsonObject(
                        tab + mapOf("details" to JsonObject(mapOf("title" to JsonPrimitive(true)))),
                    )

                    else -> tab
                }
            }
        root["customTabs"] = JsonPrimitive(JsonArray(tabs).toString())
        root.remove("moviePoster_603")
        root.remove("seriesPoster_1396")
        root.remove("characterPoster_287:1396:tv")
        root.remove("listSecondaryPoster_l1_movie:603")
        root.remove("customSecondaryPoster_tv:1396")
        root.remove("listPoster_shared_tv:1396")
        root.remove("listPoster_l1_movie:603")

        val subscriptions = previous.getValue("notification_subscriptions").jsonPrimitive.content
            .let { Json.parseToJsonElement(it).jsonObject }
            .filterKeys { key -> key != "movie_603" }
            .mapValues { (_, element) ->
                val subscription = element.jsonObject.toMutableMap()
                subscription["id"] = JsonPrimitive(subscription.getValue("id").jsonPrimitive.content)
                subscription["subscribed_at"] = JsonPrimitive("2026-06-01T00:00:00Z")
                subscription["notify_new_episodes"] = JsonPrimitive(false)
                listOf("last_known_season", "last_known_episode", "last_announced_season")
                    .forEach(subscription::remove)
                subscription.remove("poster_path")
                JsonObject(subscription)
            }
        root["notification_subscriptions"] = JsonPrimitive(JsonObject(subscriptions).toString())
        root["_profile"] = buildJsonObject { put("username", "current") }
        return JsonObject(root)
    }

    private fun fixture(name: String): JsonObject = Json.parseToJsonElement(
        requireNotNull(javaClass.getResourceAsStream("/web_backup/$name.json")) {
            "missing fixture $name"
        }.bufferedReader().use { it.readText() },
    ).jsonObject

    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content
}
