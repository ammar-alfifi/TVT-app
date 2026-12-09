package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The personal library the details pages own.
 *
 * The web keeps a title's rating, like, review and watched state in a **second** store — the flat
 * `rating_tv_1396` / `like_1396` keys — while the lists view writes `personalRating_*`. Reading only
 * the second store dropped every rating a real user made from a details page, so these tests pin the
 * flat grammar down, including the two traps in it: `watched_date_tv_` must not be read as a watched
 * flag, and `rating_tv_` must not be read as a movie id.
 */
class WebPersonalLibraryTest {

    @Test
    fun `the flat keys become one record per title, series and movie apart`() {
        val plan = planOf(
            """
            {
              "personalRatingScale": "10",
              "rating_tv_1396": "8.5",
              "like_tv_1396": "true",
              "review_tv_1396": "مسلسل عظيم",
              "watched_tv_1396": "true",
              "watched_date_tv_1396": "2025-08-13",
              "rating_603": "9",
              "like_603": "true",
              "watched_603": "true",
              "watch_date_603": "2025-01-02"
            }
            """.trimIndent(),
        )

        assertThat(plan.userMedia.map { it.itemKey }).containsExactly("tv:1396", "movie:603")

        val series = plan.userMedia.first { it.itemKey == "tv:1396" }
        assertThat(series.ref).isEqualTo(ListItemRef.Series(1396))
        assertThat(series.rating).isEqualTo(8.5)
        assertThat(series.isLiked).isTrue()
        assertThat(series.review).isEqualTo("مسلسل عظيم")
        assertThat(series.isWatched).isTrue()
        // The date survived as a date — it was not mistaken for the `watched_` boolean.
        assertThat(WebDates.formatDay(series.watchedAt)).isEqualTo("2025-08-13")

        val movie = plan.userMedia.first { it.itemKey == "movie:603" }
        assertThat(movie.ref).isEqualTo(ListItemRef.Movie(603))
        assertThat(movie.rating).isEqualTo(9.0)
        assertThat(WebDates.formatDay(movie.watchedAt)).isEqualTo("2025-01-02")
    }

    @Test
    fun `a title the web merely opened carries no decision and is not imported`() {
        val plan = planOf(
            """
            {
              "rating_tv_63351": "0",
              "like_tv_63351": "false",
              "review_tv_63351": "",
              "watched_tv_63351": "false",
              "watched_tv_2288": "true"
            }
            """.trimIndent(),
        )

        assertThat(plan.userMedia.map { it.itemKey }).containsExactly("tv:2288")
    }

    @Test
    fun `an unparseable id is skipped instead of becoming a phantom title`() {
        val plan = planOf(
            """
            {
              "rating_tv_1396_s1": "8",
              "rating_tv_abc": "7",
              "watched_episodes": "true",
              "rating_tv_1396": "8"
            }
            """.trimIndent(),
        )

        assertThat(plan.userMedia.map { it.itemKey }).containsExactly("tv:1396")
    }

    @Test
    fun `the flat rating follows the scale the backup announces`() {
        val five = planOf("""{"personalRatingScale":"5","rating_tv_1":"4.5"}""")
        val ten = planOf("""{"personalRatingScale":"10","rating_tv_1":"9"}""")

        assertThat(five.userMedia.single().rating).isEqualTo(9.0)
        assertThat(ten.userMedia.single().rating).isEqualTo(9.0)
    }

    @Test
    fun `favorite people keep their checked works and subscriptions keep their episode code`() {
        val plan = planOf(
            """
            {
              "favorite_people": ${quoted(
                """[{"id":19498,"name":"Jon Bernthal","profile_path":"/p.jpg","known_for_department":"Acting","last_checked_work_ids":[1852,753336]}]"""
            )},
              "notification_subscriptions": ${quoted(
                """{"tv_76479":{"id":"76479","name":"الرفاق","type":"tv","poster_path":"/x.jpg","last_known_season":5,"last_known_episode":"S5E8","subscribed_at":"2026-04-10T20:12:26.031Z","notify_new_season":true,"notify_new_episodes":false}}"""
            )}
            }
            """.trimIndent(),
        )

        val person = plan.favoritePeople.single()
        assertThat(person.personId).isEqualTo(19_498)
        assertThat(person.name).isEqualTo("Jon Bernthal")
        assertThat(person.lastCheckedWorkIds).isEqualTo("[1852,753336]")

        val subscription = plan.subscriptions.single()
        assertThat(subscription.mediaId).isEqualTo(76_479)
        assertThat(subscription.mediaType).isEqualTo("tv")
        assertThat(subscription.lastKnownSeason).isEqualTo(5)
        // An episode *code*, not a count — the app's own entity documents the same distinction.
        assertThat(subscription.lastKnownEpisode).isEqualTo("S5E8")
        assertThat(subscription.notifyNewEpisodes).isFalse()
        assertThat(subscription.createdAt).isNotNull()
    }

    @Test
    fun `an export writes the personal library back and the reader reads it again`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titles = listOf(
                WebTitleRow(
                    mediaId = 1396,
                    mediaType = "tv",
                    userRating = 8.5,
                    isLiked = true,
                    review = "مسلسل عظيم",
                    isWatched = true,
                    watchedAt = WebDates.parseDay("2025-08-13"),
                ),
                WebTitleRow(
                    mediaId = 603,
                    mediaType = "movie",
                    userRating = 9.0,
                    isLiked = false,
                    review = null,
                    isWatched = true,
                    watchedAt = WebDates.parseDay("2025-01-02"),
                ),
            ),
            favoritePeople = listOf(
                WebFavoritePersonRow(19_498, "Jon Bernthal", "/p.jpg", "[1852]"),
            ),
            subscriptions = listOf(
                WebSubscriptionRow(
                    mediaId = 76_479,
                    mediaType = "tv",
                    title = "الرفاق",
                    posterPath = "/x.jpg",
                    lastKnownSeason = 5,
                    lastKnownEpisode = "S5E8",
                    lastAnnouncedSeason = null,
                    notifyNewSeason = true,
                    notifyNewEpisodes = true,
                    createdAt = 1_700_000_000_000L,
                ),
            ),
        )

        val plan = planOf(payload)

        assertThat(plan.userMedia.map { it.itemKey }).containsExactly("tv:1396", "movie:603")
        val series = plan.userMedia.first { it.itemKey == "tv:1396" }
        assertThat(series.rating).isEqualTo(8.5)
        assertThat(series.isLiked).isTrue()
        assertThat(series.review).isEqualTo("مسلسل عظيم")
        assertThat(WebDates.formatDay(series.watchedAt)).isEqualTo("2025-08-13")
        // A whole number is written as `9`, not `9.0`, because the web's own field holds a number.
        assertThat(payload).contains("\"rating_603\":\"9\"")

        assertThat(plan.favoritePeople.single().personId).isEqualTo(19_498)
        assertThat(plan.subscriptions.single().lastKnownEpisode).isEqualTo("S5E8")
    }

    @Test
    fun `a share link carries no personal library`() {
        val plan = planOf("""{"customTabs":"[]"}""")

        assertThat(plan.userMedia).isEmpty()
        assertThat(plan.favoritePeople).isEmpty()
        assertThat(plan.subscriptions).isEmpty()
    }

    private fun planOf(payload: String): WebImportPlan =
        WebImportPlanner.plan(WebBackupReader.read(payload) ?: error("payload was rejected"))

    private fun quoted(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n") + "\""
}
