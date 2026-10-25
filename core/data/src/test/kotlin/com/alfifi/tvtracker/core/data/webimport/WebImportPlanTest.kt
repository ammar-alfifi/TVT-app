package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.google.common.truth.Truth.assertThat
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.junit.Test

/**
 * The import contract: every field the web wrote must survive the
 * translation, and a malformed part must degrade to a warning instead of losing a list.
 */
class WebImportPlanTest {

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a backup keeps folders, lists, order and every field flag`() {
        val plan = planOf(backup())

        assertThat(plan.folders).hasSize(1)
        assertThat(plan.folders.single().name).isEqualTo("أفلامي")
        assertThat(plan.lists.map { it.name }).containsExactly("المفضلة", "لاحقاً").inOrder()

        val favourite = plan.lists.first()
        assertThat(favourite.sourceId).isEqualTo(LIST_ID)
        assertThat(favourite.parentSourceId).isEqualTo(FOLDER_ID)
        assertThat(favourite.viewMode).isEqualTo(ListViewMode.LIST)
        assertThat(favourite.contentType).isEqualTo("series")
        // The two flags the web's own editor never exposed still travel.
        assertThat(favourite.fields).containsAtLeast(ListField.TITLE, ListField.STILL, ListField.ADULT)
        // The app-only layout toggles are switched on: the web always drew a poster and a meta line.
        assertThat(favourite.fields).containsAtLeast(ListField.IMAGE, ListField.SUBTITLE)
        assertThat(favourite.fields).doesNotContain(ListField.SUMMARY)
    }

    @Test
    fun `every valid key survives in order and an invalid one is only a warning`() {
        val plan = planOf(backup())
        val items = plan.lists.first().items

        assertThat(items.map { it.itemKey })
            .containsExactly("movie:603", "tv:1396", "tv:1396:s2", "tv:1396:s2:e5", "person:123")
            .inOrder()
        assertThat(items.map { it.position }).containsExactly(0, 1, 2, 3, 4).inOrder()
        assertThat(items.map { it.ref.itemType }).containsExactly(
            ListItemType.MOVIE,
            ListItemType.TV,
            ListItemType.SEASON,
            ListItemType.EPISODE,
            ListItemType.PERSON,
        ).inOrder()
        assertThat(plan.warnings).contains("مفتاح غير مفهوم: not-a-key")
    }

    @Test
    fun `a five point rating is doubled onto the app's ten point scale`() {
        val items = planOf(backup()).lists.first().items

        val movie = items.first { it.itemKey == "movie:603" }
        assertThat(movie.personalRating).isEqualTo(9.0)
        assertThat(movie.isLiked).isTrue()
        assertThat(movie.review).isEqualTo("رائع")
        assertThat(movie.watchedDate).isEqualTo(1_700_000_000_000L)

        // The web's global fallback key applies when the list-scoped one is absent.
        assertThat(items.first { it.itemKey == "tv:1396" }.personalRating).isEqualTo(4.0)
    }

    @Test
    fun `posters follow the web's precedence and keep their original value`() {
        val plan = planOf(backup())
        val items = plan.lists.first().items

        assertThat(items.first { it.itemKey == "movie:603" }.primaryImageSource)
            .isEqualTo("data:image/jpeg;base64,AAAA")
        assertThat(items.first { it.itemKey == "tv:1396:s2" }.primaryImageSource)
            .isEqualTo("https://image.tmdb.org/t/p/w500/s2.jpg")
        assertThat(items.first { it.itemKey == "tv:1396" }.secondaryImageSource)
            .isEqualTo("https://image.tmdb.org/t/p/w500/sec.jpg")
        // The episode falls back to its season's poster, exactly as the web's chain does.
        assertThat(items.first { it.itemKey == "tv:1396:s2:e5" }.primaryImageSource)
            .isEqualTo("https://image.tmdb.org/t/p/w500/s2.jpg")
        assertThat(plan.imageCount).isEqualTo(4)
        assertThat(plan.itemCount).isEqualTo(5)
        assertThat(plan.ratingCount).isEqualTo(2)
    }

    @Test
    fun `a shared list link keeps its items, ratings and posters`() {
        val payload = """
            {
              "id":"$LIST_ID",
              "name":"قائمة صديق",
              "type":"series",
              "viewType":"cards",
              "details":{"title":true,"summary":true},
              "items":["tv:1396","tv:1396:s1:e1"],
              "extraData":{
                "personalRating_${LIST_ID}_tv:1396": ${quoted("""{"rating":8,"liked":false,"review":"","reviewed":false,"watchedDate":null}""")},
                "listPoster_shared_tv:1396": "https://image.tmdb.org/t/p/w500/x.jpg"
              },
              "sharedAt":"2026-01-01T00:00:00.000Z"
            }
        """.trimIndent()
        val link = "https://tvt.example/list.html?data=" + Base64.encode(payload.toByteArray(Charsets.UTF_8))

        val plan = planOf(link)

        assertThat(plan.lists.single().name).isEqualTo("قائمة صديق")
        assertThat(plan.lists.single().fields).containsAtLeast(ListField.TITLE, ListField.SUMMARY)
        assertThat(plan.itemCount).isEqualTo(2)
        assertThat(plan.lists.single().items.first().personalRating).isEqualTo(8.0)
        assertThat(plan.lists.single().items.first().primaryImageSource)
            .isEqualTo("https://image.tmdb.org/t/p/w500/x.jpg")
    }

    @Test
    fun `payloads that are not web lists produce an empty plan rather than a crash`() {
        assertThat(WebBackupReader.read("hello world")).isNull()
        assertThat(WebBackupReader.read("")).isNull()

        val unrelated = WebBackupReader.read("""{"theme":"dark"}""")
        assertThat(unrelated).isNotNull()
        assertThat(WebImportPlanner.plan(unrelated!!).lists).isEmpty()
    }

    @Test
    fun `a list whose folder is missing from the payload is promoted to the root`() {
        val backup = WebBackupReader.read(
            """
            {
              "customTabs": ${quoted("""[{"id":"$LIST_ID","type":"list","tabName":"يتيم","parentId":"ghost","viewType":"cards","createdAt":1,"details":{"title":true}}]""")},
              "customTabItems_$LIST_ID": ${quoted("""["movie:1"]""")}
            }
            """.trimIndent(),
        )!!

        val plan = WebImportPlanner.plan(backup)

        assertThat(plan.lists.single().parentSourceId).isNull()
        assertThat(plan.itemCount).isEqualTo(1)
    }

    private fun planOf(payload: String): WebImportPlan =
        WebImportPlanner.plan(WebBackupReader.read(payload) ?: error("payload was rejected"))

    private fun backup(): String = """
        {
          "theme": "dark",
          "personalRatingScale": "5",
          "customTabs": ${quoted(tabsJson())},
          "customTabItems_$LIST_ID": ${quoted(itemsJson())},
          "customTabItems_$OTHER_LIST_ID": ${quoted("[]")},
          "personalRating_${LIST_ID}_movie:603": ${quoted("""{"rating":4.5,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}""")},
          "personalRating_tv:1396": ${quoted("""{"rating":2,"reviewed":false,"liked":false,"review":"","watchedDate":null}""")},
          "listPoster_${LIST_ID}_movie:603": "data:image/jpeg;base64,AAAA",
          "seriesPoster_1396_s2": "https://image.tmdb.org/t/p/w500/s2.jpg",
          "customSecondaryPoster_tv:1396": "https://image.tmdb.org/t/p/w500/sec.jpg",
          "_profile": {"username": "ammar", "passwordHash": "x", "profileImage": "", "updatedAt": "2026-01-01T00:00:00.000Z"}
        }
    """.trimIndent()

    private fun tabsJson(): String = """
        [
          {"id":"$FOLDER_ID","type":"folder","tabName":"أفلامي","parentId":null,"createdAt":1700000000000},
          {"id":"$LIST_ID","type":"list","tabName":"المفضلة","parentId":"$FOLDER_ID","viewType":"list",
           "contentType":"series","createdAt":1700000001000,
           "details":{"title":true,"rating":true,"personalRating":true,"still":true,"adult":true}},
          {"id":"$OTHER_LIST_ID","type":"list","tabName":"لاحقاً","parentId":null,"viewType":"cards",
           "contentType":"movies","createdAt":1700000002000,"details":{"title":true}}
        ]
    """.trimIndent()

    private fun itemsJson(): String =
        """["movie:603","tv:1396","tv:1396:s2","tv:1396:s2:e5","person:123","not-a-key"]"""

    private fun quoted(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n") + "\""

    private companion object {
        const val LIST_ID = "8f3a1c1e-0000-4000-8000-aaaaaaaaaaaa"
        const val FOLDER_ID = "11111111-2222-4333-8444-555555555555"
        const val OTHER_LIST_ID = "99999999-0000-4000-8000-bbbbbbbbbbbb"
    }
}
