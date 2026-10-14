package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BadgesEvaluatorTest {

    @Test
    fun `nothing unlocks from empty stats`() {
        assertThat(BadgesEvaluator.evaluate(BadgeStats(), emptySet())).isEmpty()
    }

    @Test
    fun `every catalog badge unlocks from its own stats snapshot`() {
        val cases = listOf(
            BadgeStats(moviesWatched = 1) to "watch_first_movie",
            BadgeStats(moviesWatched = 10) to "watch_10_movies",
            BadgeStats(moviesWatched = 50) to "watch_50_movies",
            BadgeStats(moviesWatched = 100) to "watch_100_movies",
            BadgeStats(seriesWatched = 1) to "watch_first_tv",
            BadgeStats(seriesWatched = 10) to "watch_10_tv",
            BadgeStats(seriesWatched = 50) to "watch_50_tv",
            BadgeStats(classicMoviesCount = 5) to "old_school",
            BadgeStats(totalRatings = 1) to "first_rating",
            BadgeStats(perfectRatings = 1) to "rating_10_perfect",
            BadgeStats(totalRatings = 25) to "rating_25",
            BadgeStats(perfectRatings = 10) to "perfect_10",
            BadgeStats(totalRatings = 100) to "rating_100",
            BadgeStats(hasLowRating = true) to "harsh_critic",
            BadgeStats(totalLikes = 1) to "first_like",
            BadgeStats(totalLikes = 25) to "like_25",
            BadgeStats(totalLikes = 100) to "like_100",
            BadgeStats(customLists = 1) to "first_list",
            BadgeStats(maxItemsInList = 10) to "list_10_items",
            BadgeStats(customLists = 10) to "list_10",
            BadgeStats(maxItemsInList = 25) to "list_25_items",
            BadgeStats(hasCloud = true) to "cloud_sync",
            BadgeStats(hasFavoritePerson = true) to "favorite_actor",
            BadgeStats(hasNotificationSub = true) to "notification_sub",
        )

        // One case per catalog entry keeps the table honest if the catalog changes.
        assertThat(cases).hasSize(BadgesCatalog.all.size)
        cases.forEach { (stats, expectedId) ->
            assertThat(BadgesEvaluator.evaluate(stats, emptySet()).map { it.id })
                .contains(expectedId)
        }
    }

    @Test
    fun `thresholds are inclusive and cascading`() {
        val earned = BadgesEvaluator.evaluate(BadgeStats(moviesWatched = 100), emptySet())

        assertThat(earned.map { it.id }).containsExactly(
            "watch_first_movie",
            "watch_10_movies",
            "watch_50_movies",
            "watch_100_movies",
        ).inOrder()
    }

    @Test
    fun `a threshold short by one does not unlock`() {
        assertThat(BadgesEvaluator.evaluate(BadgeStats(moviesWatched = 49), emptySet()).map { it.id })
            .containsExactly("watch_first_movie", "watch_10_movies").inOrder()
        assertThat(BadgesEvaluator.evaluate(BadgeStats(maxItemsInList = 24), emptySet()).map { it.id })
            .containsExactly("list_10_items")
    }

    @Test
    fun `already unlocked badges are skipped`() {
        val earned = BadgesEvaluator.evaluate(
            stats = BadgeStats(moviesWatched = 10),
            unlockedIds = setOf("watch_first_movie"),
        )

        assertThat(earned.map { it.id }).containsExactly("watch_10_movies")
    }

    @Test
    fun `results follow catalog order`() {
        val earned = BadgesEvaluator.evaluate(
            stats = BadgeStats(totalLikes = 1, customLists = 1, hasFavoritePerson = true),
            unlockedIds = emptySet(),
        )

        assertThat(earned.map { it.id })
            .containsExactly("first_like", "first_list", "favorite_actor").inOrder()
    }

    @Test
    fun `low rating needs a rating above zero`() {
        // The web treats 0 as "no rating", so only (0, 1] counts.
        assertThat(BadgesEvaluator.evaluate(BadgeStats(hasLowRating = false), emptySet())).isEmpty()
        assertThat(BadgesEvaluator.evaluate(BadgeStats(hasLowRating = true), emptySet()).map { it.id })
            .containsExactly("harsh_critic")
    }
}
