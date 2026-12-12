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
    fun `a duplicated badge scores once, however often it repeats`() {
        // An unlock is a fact, not a tally: a ledger that lists a badge twice (a merge, an
        // import, a hand-built payload) must not double its points.
        val ids = listOf("watch_first_movie", "watch_first_movie", "cloud_sync", "cloud_sync")

        assertThat(BadgesCatalog.pointsOf(ids)).isEqualTo(60)
    }

    @Test
    fun `volume alone cannot overflow or inflate the score`() {
        // 100k repetitions of one badge, and the whole catalog repeated, both stop at the
        // score of the distinct known badges — no Int overflow, no ceiling breach.
        assertThat(BadgesCatalog.pointsOf(List(100_000) { "watch_100_movies" })).isEqualTo(100)
        val catalogThriceRepeated = BadgesCatalog.all.flatMap { listOf(it.id, it.id, it.id) }
        assertThat(BadgesCatalog.pointsOf(catalogThriceRepeated))
            .isEqualTo(BadgesCatalog.totalPoints)
    }

    @Test
    fun `blank and padded ids are sanitized, case stays significant`() {
        val ids = listOf("", "  ", " watch_first_movie\t", "WATCH_FIRST_MOVIE", "nope")

        assertThat(BadgesCatalog.pointsOf(ids)).isEqualTo(10)
        assertThat(BadgesCatalog.knownIdsOf(ids)).containsExactly("watch_first_movie")
    }

    @Test
    fun `knownIdsOf trims, drops unknowns, collapses duplicates and keeps first-seen order`() {
        val ids = listOf("cloud_sync", " watch_first_movie ", "cloud_sync", "", "nope", "first_list")

        assertThat(BadgesCatalog.knownIdsOf(ids))
            .containsExactly("cloud_sync", "watch_first_movie", "first_list")
            .inOrder()
    }

    @Test
    fun `totalPoints is the catalog ceiling`() {
        assertThat(BadgesCatalog.totalPoints).isEqualTo(720)
        assertThat(BadgesCatalog.pointsOf(BadgesCatalog.all.map { it.id }))
            .isEqualTo(BadgesCatalog.totalPoints)
    }

    @Test
    fun `every catalog badge carries a positive score`() {
        // A zero or negative row would silently tax or veto its unlock in pointsOf's clamp;
        // pin the catalog itself so an editing slip fails here, not on a user's profile.
        assertThat(BadgesCatalog.all.filter { it.points <= 0 }.map { it.id }).isEmpty()
        assertThat(BadgesCatalog.all.filter { it.id.isBlank() }).isEmpty()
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
