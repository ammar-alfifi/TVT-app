package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.domain.model.ListField
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * The writer corners the round-trip tests cannot see: the byte-exact empty payload, the app-scoped
 * id fallback, raw-key handling, the watchlist opt-out of a single-list copy, the "a title is only
 * written where it carries a decision" filters, and the symmetric guards in [WebBackupEncoder].
 * The closing test pins the shared-writer contract: encoding a decoded export must reproduce the
 * same bytes per key, or the two writers have drifted apart.
 */
class WebBackupWriterEdgeCasesTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun root(payload: String): JsonObject = json.parseToJsonElement(payload).jsonObject

    private fun value(payload: String, key: String): String =
        root(payload).getValue(key).jsonPrimitive.content

    private fun list(
        id: Long = 1L,
        sourceId: String? = "l-1",
        fieldsConfig: String? = null,
    ) = WebListRow(
        id = id,
        sourceId = sourceId,
        name = "قائمة",
        folderId = null,
        viewMode = "cards",
        contentType = null,
        fieldsConfig = fieldsConfig,
        sortOrder = 0,
        createdAt = 2_000L,
    )

    // ---- empty output & ids ----

    @Test
    fun `an empty library is the web's empty backup, byte for byte`() {
        val payload = WebBackupWriter.write(emptyList(), emptyList(), emptyList())

        assertThat(payload).isEqualTo(
            "{\"customTabs\":\"[]\",\"personalRatingScale\":\"10\",\"mlate\":\"[]\",\"tvlate\":\"[]\"}",
        )
    }

    @Test
    fun `a list without a web id gets a stable app-scoped id`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(list(id = 3L, sourceId = null)),
            items = listOf(
                WebItemRow(
                    listId = 3L,
                    itemKey = "movie:603",
                    position = 0,
                    personalRating = 4.0,
                    isLiked = true,
                    review = null,
                    watchedDate = null,
                    reviewed = false,
                    customImageSource = null,
                    secondaryImageSource = null,
                ),
            ),
        )

        val tab = json.parseToJsonElement(value(payload, "customTabs")).jsonArray.single().jsonObject
        assertThat(tab.getValue("id").jsonPrimitive.content).isEqualTo("app-3")
        assertThat(value(payload, "customTabItems_app-3")).isEqualTo("[\"movie:603\"]")
        assertThat(value(payload, "personalRating_app-3_movie:603")).isEqualTo(
            "{\"rating\":4.0,\"reviewed\":false,\"liked\":true,\"review\":\"\",\"watchedDate\":null}",
        )
    }

    // ---- raw keys ----

    @Test
    fun `raw keys travel verbatim while a modelled key stays generated`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            raw = mapOf(
                "theme" to JsonPrimitive("dark"),
                "customTabs" to JsonPrimitive("stale"),
            ),
        )

        assertThat(value(payload, "theme")).isEqualTo("dark")
        // `customTabs` is rebuilt from the rows; a raw copy must never shadow it.
        assertThat(value(payload, "customTabs")).isEqualTo("[]")
    }

    // ---- scale & watchlists ----

    @Test
    fun `the rating scale follows the caller and a single-list copy keeps the watchlists home`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(list()),
            items = emptyList(),
            titles = listOf(
                WebTitleRow(
                    mediaId = 603L,
                    mediaType = "movie",
                    userRating = null,
                    isLiked = false,
                    review = null,
                    isWatched = false,
                    watchedAt = null,
                    isInWatchlist = true,
                ),
            ),
            ratingScale = 5,
            includeWatchlist = false,
        )

        assertThat(value(payload, "personalRatingScale")).isEqualTo("5")
        // A share-style copy must not clear what the web keeps in `mlate`/`tvlate`.
        assertThat(root(payload)).doesNotContainKey(WebPayloadRules.KEY_WATCHLIST_MOVIES)
        assertThat(root(payload)).doesNotContainKey(WebPayloadRules.KEY_WATCHLIST_SERIES)
    }

    @Test
    fun `watchlist ids travel as strings in one sorted array each`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titles = listOf(
                WebTitleRow(1396L, "tv", null, false, null, false, null, isInWatchlist = true),
                WebTitleRow(603L, "movie", null, false, null, false, null, isInWatchlist = true),
                WebTitleRow(604L, "movie", null, false, null, false, null, isInWatchlist = false),
            ),
        )

        assertThat(value(payload, WebPayloadRules.KEY_WATCHLIST_MOVIES)).isEqualTo("[\"603\"]")
        assertThat(value(payload, WebPayloadRules.KEY_WATCHLIST_SERIES)).isEqualTo("[\"1396\"]")
    }

    // ---- title filters ----

    @Test
    fun `a title is written only where it carries a decision`() {
        val day = requireNotNull(WebDates.parseDay("2025-08-13"))
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titles = listOf(
                // Merely opened: rating 0, blank review, nothing watched — no key at all.
                WebTitleRow(603L, "movie", 0.0, false, "  ", false, null),
                WebTitleRow(604L, "movie", 4.0, true, "جيد", true, day),
                WebTitleRow(1396L, "tv", 8.5, false, null, true, day),
                // Watched without a date keeps the flag but cannot invent a day.
                WebTitleRow(1397L, "tv", null, false, null, true, null),
            ),
        )

        val root = root(payload)
        listOf("rating_603", "like_603", "review_603", "watched_603", "watch_date_603").forEach { key ->
            assertThat(root).doesNotContainKey(key)
        }
        // Movies and series use different date keys on the web.
        assertThat(value(payload, "rating_604")).isEqualTo("4")
        assertThat(value(payload, "like_604")).isEqualTo("true")
        assertThat(value(payload, "review_604")).isEqualTo("جيد")
        assertThat(value(payload, "watched_604")).isEqualTo("true")
        assertThat(value(payload, "watch_date_604")).isEqualTo("2025-08-13")
        assertThat(root).doesNotContainKey("watched_date_tv_604")
        assertThat(value(payload, "rating_tv_1396")).isEqualTo("8.5")
        assertThat(value(payload, "watched_tv_1396")).isEqualTo("true")
        assertThat(value(payload, "watched_date_tv_1396")).isEqualTo("2025-08-13")
        assertThat(root).doesNotContainKey("watch_date_1396")
        assertThat(value(payload, "watched_tv_1397")).isEqualTo("true")
        assertThat(root).doesNotContainKey("watched_date_tv_1397")
    }

    @Test
    fun `title poster keys follow movie_ and tv_ and skip malformed ones`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titlePosters = mapOf(
                "movie_603" to "https://img/603.jpg",
                "tv_1396" to "",
                "movie_abc" to "x",
                "tv_" to "y",
                "person_5" to "z",
                "noSeparator" to "w",
            ),
        )

        val root = root(payload)
        assertThat(value(payload, "moviePoster_603")).isEqualTo("https://img/603.jpg")
        // The empty value is the web's clear tombstone and must survive.
        assertThat(root).containsKey("seriesPoster_1396")
        assertThat(value(payload, "seriesPoster_1396")).isEmpty()
        listOf("moviePoster_abc", "seriesPoster_", "personPoster_5", "noSeparator").forEach { key ->
            assertThat(root).doesNotContainKey(key)
        }
    }

    // ---- details object ----

    @Test
    fun `the details object keeps only the flags the web understands`() {
        val defaulted = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(list(fieldsConfig = null)),
            items = emptyList(),
        )
        val tab = json.parseToJsonElement(value(defaulted, "customTabs")).jsonArray.single().jsonObject

        // `fieldsConfig == null` parses to the default field set; only its web flags are written.
        assertThat(tab.getValue("details").toString()).isEqualTo(
            "{\"title\":true,\"characterName\":true,\"actorName\":true,\"rating\":true," +
                "\"duration\":true,\"personalRating\":true,\"date\":true,\"showSeriesName\":true,\"network\":true}",
        )

        val explicit = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(list(fieldsConfig = ListFieldsCodec.encode(setOf(ListField.ADULT, ListField.IMAGE)))),
            items = emptyList(),
        )
        val explicitTab = json.parseToJsonElement(value(explicit, "customTabs")).jsonArray.single().jsonObject

        // The app-only IMAGE toggle has no web flag and must not leak into the web's object;
        // the title column is off here and says so explicitly, because the web reads a
        // missing `title` flag as on.
        assertThat(explicitTab.getValue("details").toString()).isEqualTo("{\"adult\":true,\"title\":false}")
    }

    // ---- encoder guards ----

    @Test
    fun `the encoder skips personal entries it cannot address and rows without a decision`() {
        val backup = WebBackup(
            lists = emptyList(),
            folders = emptyList(),
            listPersonal = mapOf(
                // No `|` — the entry cannot be split into list and item.
                "noSeparator" to WebPersonalRecord(4.0, true, null, false, null),
                "app-1|movie:603" to WebPersonalRecord(4.0, true, null, false, null),
            ),
            globalPersonal = emptyMap(),
            images = emptyMap(),
            titlePersonal = mapOf(
                // No `:` — not an item key.
                "garbage" to WebTitlePersonal(liked = true),
                // Rating 0 and a blank review are not decisions.
                "movie:604" to WebTitlePersonal(rating = 0.0, review = "  "),
                "movie:605" to WebTitlePersonal(
                    rating = 4.0,
                    liked = true,
                    review = "جيد",
                    watched = true,
                    watchedDate = "2025-08-13",
                ),
                // A blank date is dropped even when watched.
                "tv:1396" to WebTitlePersonal(watched = true, watchedDate = " "),
                // The date survives on its own, without the watched flag.
                "tv:1397" to WebTitlePersonal(watched = false, watchedDate = "2025-08-13"),
            ),
            favoritePeople = emptyList(),
            subscriptions = emptyList(),
            ratingScale = 10,
        )

        val root = root(WebBackupEncoder.encode(backup))

        assertThat(root.keys.filter { it.contains("noSeparator") || it.contains("garbage") }).isEmpty()
        assertThat(root.getValue("personalRating_app-1_movie:603").jsonPrimitive.content).isEqualTo(
            "{\"rating\":4.0,\"reviewed\":false,\"liked\":true,\"review\":\"\",\"watchedDate\":null}",
        )
        listOf("rating_604", "like_604", "review_604", "watched_604", "watch_date_604").forEach { key ->
            assertThat(root).doesNotContainKey(key)
        }
        assertThat(root.getValue("rating_605").jsonPrimitive.content).isEqualTo("4")
        assertThat(root.getValue("like_605").jsonPrimitive.content).isEqualTo("true")
        assertThat(root.getValue("review_605").jsonPrimitive.content).isEqualTo("جيد")
        assertThat(root.getValue("watched_605").jsonPrimitive.content).isEqualTo("true")
        assertThat(root.getValue("watch_date_605").jsonPrimitive.content).isEqualTo("2025-08-13")
        assertThat(root.getValue("watched_tv_1396").jsonPrimitive.content).isEqualTo("true")
        assertThat(root).doesNotContainKey("watched_date_tv_1396")
        assertThat(root.getValue("watched_date_tv_1397").jsonPrimitive.content).isEqualTo("2025-08-13")
        assertThat(root).doesNotContainKey("watched_tv_1397")
        // Empty collections are omitted instead of written as empty keys.
        assertThat(root).doesNotContainKey(WebPayloadRules.KEY_FAVORITE_PEOPLE)
        assertThat(root).doesNotContainKey(WebPayloadRules.KEY_SUBSCRIPTIONS)
    }

    // ---- writer/encoder parity ----

    private fun richExport(day: Long): String = WebBackupWriter.write(
        folders = listOf(WebFolderRow(1L, "f-1", "مجلد", null, 0, 1_000L)),
        lists = listOf(
            WebListRow(
                id = 2L,
                sourceId = "l-2",
                name = "قائمة",
                folderId = 1L,
                viewMode = "cards",
                contentType = "series",
                fieldsConfig = ListFieldsCodec.encode(setOf(ListField.TITLE, ListField.ADULT)),
                sortOrder = 0,
                createdAt = 2_000L,
            ),
            list(id = 3L, sourceId = null),
        ),
        items = listOf(
            WebItemRow(
                listId = 2L,
                itemKey = "movie:603",
                position = 0,
                personalRating = 4.5,
                isLiked = true,
                review = "جيد",
                watchedDate = 1_723_512_000_000L,
                reviewed = true,
                customImageSource = "data:image/png;base64,AA",
                secondaryImageSource = null,
            ),
            WebItemRow(2L, "tv:1396", 1, null, false, null, null, false, null, null),
        ),
        titles = listOf(
            WebTitleRow(603L, "movie", 9.0, true, "ممتاز", true, day, isInWatchlist = true),
            WebTitleRow(1396L, "tv", null, false, null, false, null),
        ),
        favoritePeople = listOf(WebFavoritePersonRow(12L, "علي", null, "[1,2]")),
        subscriptions = listOf(
            WebSubscriptionRow(
                mediaId = 1396L,
                mediaType = "tv",
                title = "Breaking Bad",
                posterPath = "/p.jpg",
                lastKnownSeason = 5,
                lastKnownEpisode = "S5E8",
                lastAnnouncedSeason = 5,
                notifyNewSeason = true,
                notifyNewEpisodes = false,
                createdAt = 1_723_512_000_000L,
            ),
        ),
        raw = mapOf("theme" to JsonPrimitive("dark")),
        titlePosters = mapOf("movie_603" to "https://img/603.jpg", "tv_1396" to ""),
    )

    @Test
    fun `encoding a decoded export reproduces the same bytes per key`() {
        val written = richExport(requireNotNull(WebDates.parseDay("2025-08-13")))
        val reEncoded = WebBackupEncoder.encode(requireNotNull(WebBackupReader.read(written)))
        val first = root(written)
        val second = root(reEncoded)
        assertThat(second.keys).containsExactlyElementsIn(first.keys)
        first.forEach { (key, element) ->
            // `customTabs` is compared semantically below: the writer joins Kotlin values while the
            // encoder joins a JsonArray, so the two texts differ only in whitespace between tabs.
            if (key == WebPayloadRules.KEY_TABS) return@forEach
            assertThat(second.getValue(key).toString()).isEqualTo(element.toString())
        }
        assertThat(json.parseToJsonElement(second.getValue(WebPayloadRules.KEY_TABS).jsonPrimitive.content))
            .isEqualTo(json.parseToJsonElement(first.getValue(WebPayloadRules.KEY_TABS).jsonPrimitive.content))
    }
}
