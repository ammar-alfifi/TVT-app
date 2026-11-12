package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * The corners of [WebBackupReader] the fixture round trips cannot reach: the share-link transport
 * variants, the warning path for unreadable parts, the numeric guards of the personal parser, and
 * the web's poster-key precedence ([WebImageKeys]) for the character/person/episode branches.
 * The happy paths live in `WebPayloadCodecTest` and `WebImportPlanTest`.
 */
class WebBackupReaderEdgeCasesTest {

    private fun quoted(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"") + "\""

    private fun shareBody(): String {
        val personal = """{"rating":4,"liked":true,"review":"","reviewed":false,"watchedDate":null}"""
        return """
        {
          "id":"share-1",
          "name":"قائمة",
          "viewType":"cards",
          "items":["movie:603","tv:1396"],
          "extraData": {
            "personalRating_share-1_movie:603": ${quoted(personal)},
            "moviePoster_603": "data:image/png;base64,AA"
          }
        }
        """.trimIndent()
    }

    // ---- share-link transport ----

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a bare base64 share payload is read without a data prefix`() {
        val encoded = Base64.encode(shareBody().toByteArray(Charsets.UTF_8))

        val backup = requireNotNull(WebBackupReader.read(encoded))

        assertThat(backup.lists).hasSize(1)
        assertThat(backup.lists.single().sourceId).isEqualTo("share-1")
        assertThat(backup.lists.single().itemKeys).containsExactly("movie:603", "tv:1396").inOrder()
        assertThat(requireNotNull(backup.listPersonal["share-1|movie:603"]).liked).isTrue()
        assertThat(backup.images).containsEntry("moviePoster_603", "data:image/png;base64,AA")
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a share link keeps only the payload before the ampersand`() {
        val encoded = Base64.encode(shareBody().toByteArray(Charsets.UTF_8))
        val link = "https://shownow.pages.dev/list?data=$encoded&ref=tg"

        val backup = requireNotNull(WebBackupReader.read(link))

        assertThat(backup.lists.single().sourceId).isEqualTo("share-1")
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a share payload without identity falls back to the web's shared defaults`() {
        val encoded = Base64.encode("""{"items":["movie:603"],"extraData":{}}""".toByteArray(Charsets.UTF_8))

        val list = requireNotNull(WebBackupReader.read(encoded)).lists.single()

        assertThat(list.sourceId).isEqualTo("shared")
        assertThat(list.name).isEqualTo("قائمة مشتركة")
        assertThat(list.viewType).isEqualTo("cards")
    }

    // ---- warnings ----

    @Test
    fun `an unreadable customTabs value is reported instead of thrown`() {
        val backup = requireNotNull(WebBackupReader.readBackupObject("""{"customTabs":"nope"}"""))

        assertThat(backup.warnings).containsExactly("تعذّرت قراءة إحدى القوائم.")
        assertThat(backup.lists).isEmpty()
    }

    @Test
    fun `an unreadable item array is reported and the list keeps no items`() {
        val tabs = """[{"id":"l1","type":"list","tabName":"قائمة"}]"""
        val payload = """{"customTabs":${quoted(tabs)},"customTabItems_l1":"nope"}"""

        val backup = requireNotNull(WebBackupReader.readBackupObject(payload))

        assertThat(backup.warnings).containsExactly("تعذّر قراءة عناصر إحدى القوائم.")
        assertThat(backup.lists.single().itemKeys).isEmpty()
    }

    @Test
    fun `an unreadable personal value is reported with its key`() {
        val payload = """{"customTabs":"[]","personalRating_movie:603":"nope"}"""

        val backup = requireNotNull(WebBackupReader.readBackupObject(payload))

        assertThat(backup.warnings).containsExactly("قيمة غير مفهومة: personalRating_movie:603")
        assertThat(backup.globalPersonal).isEmpty()
    }

    // ---- personal guards ----

    @Test
    fun `a zero or negative rating is not a decision`() {
        listOf("0", "-1").forEach { rating ->
            val personal = """{"rating":$rating,"liked":false,"review":"","reviewed":false,"watchedDate":null}"""
            val payload = """{"customTabs":"[]","personalRating_movie:603":${quoted(personal)}}"""

            val record = requireNotNull(WebBackupReader.readBackupObject(payload)!!.globalPersonal["movie:603"])

            assertThat(record.rating).isNull()
        }
    }

    @Test
    fun `a fractional rating survives the personal parser`() {
        val personal = """{"rating":0.5,"liked":false,"review":"","reviewed":false,"watchedDate":null}"""
        val payload = """{"customTabs":"[]","personalRating_movie:603":${quoted(personal)}}"""

        val record = requireNotNull(WebBackupReader.readBackupObject(payload)!!.globalPersonal["movie:603"])

        assertThat(record.rating).isEqualTo(0.5)
    }

    // ---- collection guards ----

    @Test
    fun `the watchlist arrays skip malformed ids and ignore unreadable text`() {
        val payload = """{"customTabs":"[]","mlate":"[\"1\",\"x\",2,null]","tvlate":"nope"}"""

        val backup = requireNotNull(WebBackupReader.readBackupObject(payload))

        assertThat(backup.watchlistMovieIds).containsExactly(1L, 2L)
        assertThat(backup.watchlistSeriesIds).isEmpty()
    }

    @Test
    fun `a favorite person without an id or a name is skipped`() {
        val people = """[{"id":1,"name":"n","last_checked_work_ids":"oops"},{"name":"no-id"},{"id":2}]"""
        val payload = """{"customTabs":"[]","favorite_people":${quoted(people)}}"""

        val kept = requireNotNull(WebBackupReader.readBackupObject(payload)).favoritePeople

        assertThat(kept).hasSize(1)
        assertThat(kept.single().personId).isEqualTo(1L)
        // Unreadable checked works fall back to the web's empty array.
        assertThat(kept.single().lastCheckedWorkIds).isEqualTo("[]")
    }

    @Test
    fun `a subscription needs a numeric id and a known type — notify flags default to true`() {
        // The web stores the map as one JSON string whose values are objects, not re-encoded strings.
        val subscriptions = listOf(
            "tv_1" to """{"id":"1","type":"tv","name":"A"}""",
            "tv_2" to """{"id":"x","type":"tv","name":"B"}""",
            "tv_3" to """{"id":"3","type":"season","name":"C"}""",
            "tv_4" to """{"id":"4","type":"movie","name":"D"}""",
        ).joinToString(separator = ",", prefix = "{", postfix = "}") { (key, json) -> "\"$key\":$json" }
        val payload = """{"customTabs":"[]","notification_subscriptions":${quoted(subscriptions)}}"""

        val kept = requireNotNull(WebBackupReader.readBackupObject(payload)).subscriptions

        assertThat(kept.map { it.mediaId }).containsExactly(1L, 4L).inOrder()
        val first = kept.first()
        assertThat(first.notifyNewSeason).isTrue()
        assertThat(first.notifyNewEpisodes).isTrue()
        assertThat(first.subscribedAt).isNull()
        assertThat(first.lastKnownEpisode).isNull()
    }

    // ---- tab guards ----

    @Test
    fun `a tab without a uuid is addressed by its position and a null parentId is dropped`() {
        val tabs = """[{"id":"","type":"list","tabName":"قائمة","parentId":"null"}]"""
        val payload = """{"customTabs":${quoted(tabs)}}"""

        val list = requireNotNull(WebBackupReader.readBackupObject(payload)).lists.single()

        assertThat(list.sourceId).isEqualTo("legacy-0")
        assertThat(list.parentSourceId).isNull()
    }

    @Test
    fun `read trims the payload before judging its shape`() {
        val backup = requireNotNull(WebBackupReader.read("""  {"customTabs":"[]"}  """))

        assertThat(backup.lists).isEmpty()
    }

    // ---- WebImageKeys precedence ----

    @Test
    fun `a character poster looks up the item key, then the person id`() {
        val images = mapOf(
            "characterPoster_character:12:34" to "keyed",
            "characterPoster_12" to "person",
            "moviePoster_12" to "movie",
        )

        assertThat(WebImageKeys.primary(images, "l1", "character:12:34")).isEqualTo("keyed")
        assertThat(WebImageKeys.primary(images - "characterPoster_character:12:34", "l1", "character:12:34"))
            .isEqualTo("person")
        assertThat(WebImageKeys.primary(mapOf("moviePoster_12" to "movie"), "l1", "character:12:34"))
            .isEqualTo("movie")
        assertThat(WebImageKeys.primary(emptyMap(), "l1", "character:12:34")).isNull()
    }

    @Test
    fun `a person poster follows the same precedence as a character's`() {
        val images = mapOf(
            "characterPoster_person:77" to "keyed",
            "characterPoster_77" to "person",
            "moviePoster_77" to "movie",
        )

        assertThat(WebImageKeys.primary(images, "l1", "person:77")).isEqualTo("keyed")
        assertThat(WebImageKeys.primary(images - "characterPoster_person:77", "l1", "person:77"))
            .isEqualTo("person")
        assertThat(WebImageKeys.primary(mapOf("moviePoster_77" to "movie"), "l1", "person:77"))
            .isEqualTo("movie")
    }

    @Test
    fun `an episode prefers its own still, then the season, then the series poster`() {
        val images = mapOf(
            "seriesPoster_1396_s2_e5" to "episode",
            "seriesPoster_1396_s2" to "season",
            "seriesPoster_1396" to "series",
        )

        assertThat(WebImageKeys.primary(images, "l1", "tv:1396:s2:e5")).isEqualTo("episode")
        assertThat(WebImageKeys.primary(images - "seriesPoster_1396_s2_e5", "l1", "tv:1396:s2:e5"))
            .isEqualTo("season")
        assertThat(WebImageKeys.primary(mapOf("seriesPoster_1396" to "series"), "l1", "tv:1396:s2:e5"))
            .isEqualTo("series")
    }

    @Test
    fun `a season poster falls back to the series and a movie may borrow the series poster`() {
        val images = mapOf("seriesPoster_1396_s2" to "season", "seriesPoster_1396" to "series")

        assertThat(WebImageKeys.primary(images, "l1", "tv:1396:s2")).isEqualTo("season")
        assertThat(WebImageKeys.primary(mapOf("seriesPoster_1396" to "series"), "l1", "tv:1396:s2"))
            .isEqualTo("series")
        assertThat(WebImageKeys.primary(mapOf("seriesPoster_603" to "series"), "l1", "movie:603"))
            .isEqualTo("series")
        assertThat(
            WebImageKeys.primary(
                mapOf("moviePoster_603" to "movie", "seriesPoster_603" to "series"),
                "l1",
                "movie:603",
            ),
        ).isEqualTo("movie")
    }

    @Test
    fun `a list-scoped poster wins over the shared one and blanks are clear tombstones`() {
        val images = mapOf(
            "listPoster_l1_movie:603" to "scoped",
            "listPoster_shared_movie:603" to "shared",
        )

        assertThat(WebImageKeys.primary(images, "l1", "movie:603")).isEqualTo("scoped")
        assertThat(WebImageKeys.primary(images - "listPoster_l1_movie:603", "l1", "movie:603"))
            .isEqualTo("shared")
        // A blank value is the web's way of clearing a poster, not artwork.
        assertThat(
            WebImageKeys.primary(
                mapOf("listPoster_l1_movie:603" to "", "moviePoster_603" to "movie"),
                "l1",
                "movie:603",
            ),
        ).isEqualTo("movie")
        assertThat(WebImageKeys.primary(mapOf("listPoster_l1_movie:603" to ""), "l1", "movie:603")).isNull()
    }

    @Test
    fun `a secondary poster has its own shared key and tombstones`() {
        val images = mapOf(
            "listSecondaryPoster_l1_movie:603" to "scoped",
            "listSecondaryPoster_shared_movie:603" to "shared",
            "customSecondaryPoster_movie:603" to "custom",
        )

        assertThat(WebImageKeys.secondary(images, "l1", "movie:603")).isEqualTo("scoped")
        assertThat(WebImageKeys.secondary(images - "listSecondaryPoster_l1_movie:603", "l1", "movie:603"))
            .isEqualTo("shared")
        assertThat(
            WebImageKeys.secondary(
                mapOf("listSecondaryPoster_shared_movie:603" to "", "customSecondaryPoster_movie:603" to "custom"),
                "l1",
                "movie:603",
            ),
        ).isEqualTo("custom")
    }

    @Test
    fun `a value of the wrong JSON type is ignored instead of crashing the read`() {
        // The cloud path parses a document the server holds and has no handler around the reader:
        // an object where a number belongs used to throw ClassCastException out of sign-in.
        val payload = buildJsonObject {
            put(
                "customTabs",
                """[{"id":"l1","type":"list","tabName":"قائمة","createdAt":{}}]""",
            )
            put("customTabItems_l1", """["movie:603"]""")
            put(
                "personalRating_l1_movie:603",
                """{"rating":{"v":8},"liked":[true],"watchedDate":{}}""",
            )
            put(
                "notification_subscriptions",
                """{"tv_9":{"id":9,"type":"tv","name":"مسلسل","last_known_season":[]}}""",
            )
        }.toString()

        val backup = WebBackupReader.read(payload)

        assertThat(backup).isNotNull()
        assertThat(backup?.lists?.map { it.name }).containsExactly("قائمة")
        assertThat(backup?.subscriptions?.single()?.lastKnownSeason).isNull()
    }
}
