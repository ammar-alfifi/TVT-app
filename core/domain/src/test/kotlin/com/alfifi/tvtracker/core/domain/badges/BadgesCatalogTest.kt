package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BadgesCatalogTest {

    @Test
    fun `catalog keeps the web order and ids`() {
        assertThat(BadgesCatalog.all.map { it.id }).containsExactly(
            "watch_first_movie",
            "watch_10_movies",
            "watch_50_movies",
            "watch_100_movies",
            "watch_first_tv",
            "watch_10_tv",
            "watch_50_tv",
            "old_school",
            "first_rating",
            "rating_10_perfect",
            "rating_25",
            "perfect_10",
            "rating_100",
            "harsh_critic",
            "first_like",
            "like_25",
            "like_100",
            "first_list",
            "list_10_items",
            "list_10",
            "list_25_items",
            "cloud_sync",
            "favorite_actor",
            "notification_sub",
        ).inOrder()
    }

    @Test
    fun `every badge id is unique`() {
        val ids = BadgesCatalog.all.map { it.id }
        assertThat(ids).containsNoDuplicates()
    }

    @Test
    fun `total points equal the catalog sum`() {
        assertThat(BadgesCatalog.pointsOf(BadgesCatalog.all.map { it.id })).isEqualTo(720)
    }

    @Test
    fun `points only count known badges`() {
        assertThat(BadgesCatalog.pointsOf(listOf("watch_first_movie", "nope"))).isEqualTo(10)
        assertThat(BadgesCatalog.pointsOf(emptyList())).isEqualTo(0)
    }

    @Test
    fun `byCategory groups the catalog`() {
        assertThat(BadgesCatalog.byCategory(BadgeCategory.WATCHING)).hasSize(8)
        assertThat(BadgesCatalog.byCategory(BadgeCategory.RATING)).hasSize(6)
        assertThat(BadgesCatalog.byCategory(BadgeCategory.LIKING)).hasSize(3)
        assertThat(BadgesCatalog.byCategory(BadgeCategory.LISTS)).hasSize(4)
        assertThat(BadgesCatalog.byCategory(BadgeCategory.SPECIAL)).hasSize(3)
        assertThat(BadgesCatalog.byCategory(null)).hasSize(BadgesCatalog.all.size)
    }

    @Test
    fun `byId resolves a badge`() {
        assertThat(BadgesCatalog.byId("cloud_sync")?.points).isEqualTo(50)
        assertThat(BadgesCatalog.byId("missing")).isNull()
    }
}
