package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.format.toJson
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonArray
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

    // ---- the app's own export file ----

    @Test
    fun `a list exported by the app is read back as one list`() {
        // Exactly what ExportListDialog's «ملف البيانات» writes; before this the reader saw an
        // object without `customTabs` and rejected the app's own file as invalid.
        val exported = buildJsonObject {
            put("name", "أفلامي")
            put("description", "قائمة قديمة")
            put("exportedAt", 1_700_000_000_000L)
            put("count", 2)
            put(
                "items",
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("key", "movie:603")
                            put("type", "movie")
                            put("title", "The Matrix")
                        },
                        buildJsonObject {
                            put("key", "tv:1396")
                            put("type", "tv")
                            put("title", "Breaking Bad")
                        },
                    ),
                ),
            )
        }.toString()

        val backup = requireNotNull(WebBackupReader.read(exported))

        assertThat(backup.lists).hasSize(1)
        assertThat(backup.lists.single().name).isEqualTo("أفلامي")
        assertThat(backup.lists.single().itemKeys)
            .containsExactly("movie:603", "tv:1396").inOrder()
        assertThat(backup.lists.single().details?.get("summary")).isNotNull()
    }

    @Test
    fun `two different exports are two different lists`() {
        // A constant source id made every export the same list, so importing a second file merged
        // it into the first (items appended, the first file's name kept).
        val first = exportFile(name = "أفلامي", keys = listOf("movie:603"))
        val second = exportFile(name = "مسلسلاتي", keys = listOf("tv:1396"))

        val firstId = requireNotNull(WebBackupReader.read(first)).lists.single().sourceId
        val secondId = requireNotNull(WebBackupReader.read(second)).lists.single().sourceId

        assertThat(firstId).isNotEqualTo(secondId)
        // The same file imported twice still lands on one list: that is the idempotency promise.
        assertThat(requireNotNull(WebBackupReader.read(first)).lists.single().sourceId)
            .isEqualTo(firstId)
    }

    private fun exportFile(name: String, keys: List<String>): String = buildJsonObject {
        put("name", name)
        put("description", "وصف")
        put("exportedAt", 1_700_000_000_000L)
        put("count", keys.size)
        put(
            "items",
            JsonArray(keys.map { key -> buildJsonObject { put("key", key) } }),
        )
    }.toString()

    @Test
    fun `a list exported by the app keeps its items' own state through the import`() {
        // The export is the file the dialog offers as the re-importable one. It used to carry the
        // item keys and nothing about them, so an export → import cycle dropped every rating,
        // like, review and watched date the list held.
        val json = CustomListExport(
            listName = "تقييماتي",
            description = null,
            items = listOf(ratedItem("movie:603", rating = 9.0, liked = true, watched = 1_700_000_000_000L)),
            exportedAt = 1L,
        ).toJson()

        val backup = requireNotNull(WebBackupReader.read(json))

        val record = requireNotNull(backup.listPersonal.values.single())
        assertThat(record.rating).isEqualTo(9.0)
        assertThat(record.liked).isTrue()
        assertThat(record.review).isEqualTo("مراجعة")
        assertThat(record.reviewed).isTrue()
        assertThat(record.watchedDate).isEqualTo(1_700_000_000_000L)
    }

    @Test
    fun `an exported list with no per-item state creates no empty personal records`() {
        val json = CustomListExport(
            listName = "قائمة",
            description = null,
            items = listOf(
                ListItem(
                    itemKey = "movie:603",
                    itemType = ListItemType.MOVIE,
                    title = "The Matrix",
                    subtitle = null,
                    workTitle = null,
                    imagePath = null,
                    imageKind = ListImageKind.POSTER,
                    personalRating = null,
                    customImagePath = null,
                    position = 0,
                ),
            ),
            exportedAt = 1L,
        ).toJson()

        val backup = requireNotNull(WebBackupReader.read(json))

        assertThat(backup.listPersonal).isEmpty()
        assertThat(backup.lists.single().itemKeys).containsExactly("movie:603")
    }

    private fun ratedItem(
        key: String,
        rating: Double,
        liked: Boolean,
        watched: Long,
    ): ListItem = ListItem(
        itemKey = key,
        itemType = ListItemType.MOVIE,
        title = "The Matrix",
        subtitle = null,
        workTitle = null,
        imagePath = null,
        imageKind = ListImageKind.POSTER,
        personalRating = rating,
        customImagePath = null,
        position = 0,
        isLiked = liked,
        review = "مراجعة",
        watchedDate = watched,
        reviewed = true,
    )

    @Test
    fun `a web backup without customTabs is not mistaken for an export file`() {
        val payload = buildJsonObject {
            put("customTabItems_l1", """["movie:603"]""")
            put("name", "قائمة")
        }.toString()

        assertThat(WebBackupReader.read(payload)?.lists).isEmpty()
    }

    @Test
    fun `an oversized share payload is refused before decoding`() {
        // BUG-10: same ceiling as the deep-link router.
        val huge = "data=" + "A".repeat(300 * 1024)

        assertThat(WebBackupReader.read(huge)).isNull()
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
