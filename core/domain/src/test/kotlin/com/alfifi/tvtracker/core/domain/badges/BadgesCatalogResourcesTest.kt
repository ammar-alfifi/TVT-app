package com.alfifi.tvtracker.core.domain.badges

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The catalog is presented entirely from resources (BUG-03). A badge whose title id was copy-pasted
 * from a neighbouring row would silently show the wrong text in both locales, which no compile step
 * catches — so the ids are pinned here.
 */
class BadgesCatalogResourcesTest {

    @Test
    fun `every badge carries both text resources`() {
        val missing = BadgesCatalog.all.filter { it.titleRes == 0 || it.descriptionRes == 0 }

        assertThat(missing.map { it.id }).isEmpty()
    }

    @Test
    fun `no two badges share a title or a description resource`() {
        val badges = BadgesCatalog.all

        assertThat(badges.map { it.titleRes }.toSet()).hasSize(badges.size)
        assertThat(badges.map { it.descriptionRes }.toSet()).hasSize(badges.size)
    }

    @Test
    fun `the catalog ids stay unique and stable`() {
        val ids = BadgesCatalog.all.map { it.id }

        assertThat(ids.toSet()).hasSize(ids.size)
        // The ids are a wire contract: the backup format stores them, the notification body looks
        // them up, and a stored unlock is a set of them. A rename is a migration, so it is pinned
        // here rather than discovered by a user with a badge that no longer resolves.
        assertThat(ids).containsExactly(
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
}
