package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * The import contract: every field the web wrote must survive the
 * translation, and a malformed part must degrade to a warning instead of losing a list.
 */
class WebImportPlanTest {

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `a list-scoped episode score stays in its list while a global one is the episode's`() {
        val plan = planOf(
            """
            {
              "personalRatingScale": "10",
              "customTabs": "[{\"id\":\"l1\",\"type\":\"list\",\"tabName\":\"حلقات\",\"viewType\":\"cards\",\"createdAt\":1}]",
              "customTabItems_l1": "[\"tv:60059:s5:e10\",\"tv:60059:s5:e11\"]",
              "personalRating_l1_tv:60059:s5:e10": "{\"rating\":9,\"reviewed\":false,\"liked\":false,\"review\":\"\",\"watchedDate\":null}",
              "personalRating_tv:60059:s5:e11": "{\"rating\":8,\"reviewed\":false,\"liked\":true,\"review\":\"\",\"watchedDate\":null}"
            }
            """.trimIndent(),
        )

        // Only the episode's own record becomes an episode row: a score given inside a list is that
        // list row's personal state, and promoting it made it appear on the series page and in
        // «تقييماتي» as if the episode itself had been rated.
        assertThat(plan.episodes.map { it.episode }).containsExactly(11)
        assertThat(plan.episodes.single().userRating).isEqualTo(8.0)
        assertThat(plan.episodes.single().isLiked).isTrue()
        // The list keeps its own score for the episode it holds.
        assertThat(plan.lists.single().items.first { it.itemKey == "tv:60059:s5:e10" }.personalRating)
            .isEqualTo(9.0)
    }

    @Test
    fun `a completed series expands to every regular episode`() {
        val planned = PlannedUserMedia(
            ref = ListItemRef.Series(60059),
            itemKey = "tv:60059",
            rating = null,
            isLiked = false,
            review = null,
            isWatched = true,
            watchedAt = 123L,
        )
        val seasons = listOf(
            SeasonSummary(0, "specials", null, null, null, 10),
            SeasonSummary(1, "s1", null, null, null, 3),
            SeasonSummary(2, "s2", null, null, null, 2),
        )

        val episodes = WebImportPlanner.completedSeriesEpisodes(planned, seasons)

        assertThat(episodes).hasSize(5)
        assertThat(episodes.map { it.season to it.episode })
            .containsExactly(1 to 1, 1 to 2, 1 to 3, 2 to 1, 2 to 2).inOrder()
        assertThat(episodes.all { it.watchedAt == 123L }).isTrue()
        assertThat(episodes.first { it.season == 1 }.seasonTotal).isEqualTo(3)
        assertThat(WebImportPlanner.completedSeriesEpisodes(planned.copy(isWatched = false), seasons))
            .isEmpty()
    }

    @Test
    fun `watchlist arrays and global title ratings become user media`() {
        val plan = planOf(
            """
            {
              "personalRatingScale": "10",
              "mlate": "[603,\"550\"]",
              "tvlate": "[\"1396\"]",
              "personalRating_tv:1396": "{\"rating\":8,\"reviewed\":true,\"liked\":false,\"review\":\"\",\"watchedDate\":1700000000000}"
            }
            """.trimIndent(),
        )

        assertThat(plan.userMedia.map { it.itemKey })
            .containsExactly("movie:603", "movie:550", "tv:1396")

        val movie = plan.userMedia.first { it.itemKey == "movie:603" }
        assertThat(movie.isInWatchlist).isTrue()
        assertThat(movie.rating).isNull()

        val series = plan.userMedia.first { it.itemKey == "tv:1396" }
        assertThat(series.isInWatchlist).isTrue()
        assertThat(series.rating).isEqualTo(8.0)
        assertThat(series.isWatched).isTrue()
        assertThat(series.watchedAt).isEqualTo(1_700_000_000_000L)
    }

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
        assertThat(plan.warnings).contains("مرجع غير مفهوم: not-a-key")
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
        val payload =
            """
                {
                  "id":"$LIST_ID",
                  "name":"قائمة صديق",
                  "type":"series",
                  "viewType":"cards",
                  "details":{"title":true,"summary":true},
                  "items":["tv:1396","tv:1396:s1:e1"],
                  "extraData":{
                    "personalRating_${LIST_ID}_tv:1396": ${quoted(
                """{"rating":8,"liked":false,"review":"","reviewed":false,"watchedDate":null}"""
            )},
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
              "customTabs": ${quoted(
                """[{"id":"$LIST_ID","type":"list","tabName":"يتيم","parentId":"ghost","viewType":"cards","createdAt":1,"details":{"title":true}}]"""
            )},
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

    private fun backup(): String =
        """
            {
              "theme": "dark",
              "personalRatingScale": "5",
              "customTabs": ${quoted(tabsJson())},
              "customTabItems_$LIST_ID": ${quoted(itemsJson)},
              "customTabItems_$OTHER_LIST_ID": ${quoted("[]")},
              "personalRating_${LIST_ID}_movie:603": ${quoted(
            """{"rating":4.5,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}"""
        )},
              "personalRating_tv:1396": ${quoted(
            """{"rating":2,"reviewed":false,"liked":false,"review":"","watchedDate":null}"""
        )},
              "listPoster_${LIST_ID}_movie:603": "data:image/jpeg;base64,AAAA",
              "seriesPoster_1396_s2": "https://image.tmdb.org/t/p/w500/s2.jpg",
              "customSecondaryPoster_tv:1396": "https://image.tmdb.org/t/p/w500/sec.jpg",
              "_profile": {"username": "ammar", "passwordHash": "x", "profileImage": "", "updatedAt": "2026-01-01T00:00:00.000Z"}
            }
        """.trimIndent()

    private fun tabsJson(): String =
        """
        [
          {"id":"$FOLDER_ID","type":"folder","tabName":"أفلامي","parentId":null,"createdAt":1700000000000},
          {"id":"$LIST_ID","type":"list","tabName":"المفضلة","parentId":"$FOLDER_ID","viewType":"list",
           "contentType":"series","createdAt":1700000001000,
           "details":{"title":true,"rating":true,"personalRating":true,"still":true,"adult":true}},
          {"id":"$OTHER_LIST_ID","type":"list","tabName":"لاحقاً","parentId":null,"viewType":"cards",
           "contentType":"movies","createdAt":1700000002000,"details":{"title":true}}
        ]
        """.trimIndent()

    private val itemsJson =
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
