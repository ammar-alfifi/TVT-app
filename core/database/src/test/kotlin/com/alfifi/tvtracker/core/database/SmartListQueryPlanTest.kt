package com.alfifi.tvtracker.core.database

import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The single plan: every projection comes from one body with bound values. */
class SmartListQueryPlanTest {

    @Test
    fun `page is bounded and ordered by identity`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                yearFrom = 2000,
                minImdb = 8.0,
                excludedListId = 17,
                sort = SmartListSort.RATING,
                offset = 20,
                limit = 50,
            ),
        )
        assertThat(query.sql).contains("LIMIT ? OFFSET ?")
        assertThat(query.sql).contains("smart_list_exclusions")
        assertThat(query.sql).contains("m.mediaType = ?")
        assertThat(query.sql).contains("m.mediaId ASC")
        // The kind once per source branch (ك5), then the rules and the page window.
        assertThat(query.argCount).isEqualTo(9)
    }

    @Test
    fun `preview reuses the conditions and the order of the rows`() {
        val params = SmartListQuery.Params(
            scope = SmartListScope.SERIES,
            yearTo = 2016,
            personalStatus = SmartListPersonalStatus.UNWATCHED,
            sort = SmartListSort.NAME,
        )
        val preview = SmartListQuery.preview(params)
        val rows = SmartListQuery.page(params)
        // The conditions appear once for the count and once for the cover, never a third copy.
        assertThat(preview.argCount).isEqualTo(2 * (rows.argCount - 2))
        assertThat(preview.sql).contains("COUNT(*)")
        assertThat(preview.sql).contains("posterPath")
        assertThat(rows.sql).contains("ORDER BY title COLLATE NOCASE ASC, m.mediaType, m.mediaId ASC")
    }

    @Test
    fun `a scoped plan pushes its kind into every source branch and a wide one pushes nothing`() {
        val movies = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.MOVIES),
        )
        // Where the type is part of the row's identity, dropping the other kind cannot change a row.
        assertThat(movies.sql).contains("FROM browse_items WHERE mediaType = ?")
        assertThat(movies.sql).contains("FROM user_media WHERE mediaType = ?")
        assertThat(movies.sql).contains("FROM custom_list_items WHERE itemType = ?")

        // «كل الأعمال» has no kind to push, and no rule may be pushed: a MAX loser that satisfies
        // the aggregate's own winner is not the row the plan returns (ك5).
        val works = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS))
        assertThat(works.sql).contains("WHERE mediaType IN ('movie', 'tv')")
        assertThat(works.sql).doesNotContain("WHERE mediaType = ?")
        assertThat(works.sql).contains("COALESCE(m.isAdult, 0) = 0")
    }

    @Test
    fun `an episode scope cannot carry an IMDb rule`() {
        val params = SmartListQuery.Params(
            scope = SmartListScope.EPISODES,
            minImdb = 7.0,
        )
        assertThat(runCatching { SmartListQuery.page(params) }.exceptionOrNull())
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `episodes have their own identity, status and year source`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                personalStatus = SmartListPersonalStatus.LIKED,
                excludedListId = 3,
            ),
        )
        assertThat(query.sql).contains("e.season AS season, e.episode AS episode")
        // The episode's own like, with the row of this very list read first.
        assertThat(query.sql).contains("i.listId = 3")
        assertThat(query.sql).contains("e.isLiked")
        assertThat(query.sql).contains(":s' || e.season || ':e' || e.episode")
        assertThat(query.sql).contains("s.releaseDate")
    }

    @Test
    fun `no legacy column or wide-open cache remains in the plan`() {
        val sql = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS)).sql
        assertThat(sql).doesNotContain("rulesJson")
        assertThat(sql).doesNotContain("custom_list_exclusions` (`mediaType")
        assertThat(SmartListQuery.REVISION_SQL).contains("smart_list_exclusions")
        assertThat(SmartListQuery.REVISION_SQL).contains("episodes")
    }

    @Test
    fun `a rating on this list's own row wins over the library record`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                excludedListId = 42,
                sort = SmartListSort.RATING,
            ),
        ).sql

        // The own-list subquery comes before `um.userRating` inside the COALESCE, so a score typed
        // on a smart list's card is the one the row (and the «تقييمي» rule) reads back.
        val ownRow = sql.indexOf("i.listId = 42 AND i.itemKey")
        assertThat(ownRow).isGreaterThan(-1)
        assertThat(sql.indexOf("um.userRating")).isGreaterThan(ownRow)
        // A like follows the same precedence.
        assertThat(sql.indexOf("i.listId = 42 AND i.itemKey", ownRow + 1)).isGreaterThan(ownRow)
    }

    @Test
    fun `the row reads this list's own note and images before any other record`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 42),
        ).sql

        // Own row first, library record second — the same precedence the score already had.
        val own = sql.indexOf("(SELECT i.review FROM custom_list_items i WHERE i.listId = 42")
        assertThat(own).isGreaterThan(-1)
        assertThat(sql.indexOf("NULLIF(um.review, '')")).isGreaterThan(own)
        // Both custom images and the watched date live on this very list's row.
        listOf("customImagePath", "secondaryImagePath", "watchedDate", "addedAt").forEach { column ->
            assertThat(sql).contains("(SELECT i.$column FROM custom_list_items i WHERE i.listId = 42")
        }
    }

    @Test
    fun `an episode's review rule counts a note written on this list's own row`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                reviewedOnly = true,
                excludedListId = 5,
            ),
        ).sql

        assertThat(sql).contains("NULLIF((SELECT i.review FROM custom_list_items i WHERE i.listId = 5")
        // And the very same expression is the column the card draws.
        assertThat(sql).contains("AS review")
    }

    @Test
    fun `an episode's backdrop is its still first and its show's art second`() {
        val sql = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.EPISODES)).sql
        assertThat(sql).contains("COALESCE(e.stillPath, s.backdropPath) AS backdropPath")
    }

    @Test
    fun `a plan without a list drops the own-row branch entirely`() {
        val sql = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS)).sql
        assertThat(sql).doesNotContain("i.listId =")
    }

    @Test
    fun `a negative list id is rejected instead of inlined`() {
        assertThat(
            runCatching {
                SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS, excludedListId = -1))
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `an episode plan without a list never builds a one-argument COALESCE`() {
        // `COALESCE(x)` is not SQL: without a list there is nothing to prefer, so the column is
        // the whole expression. The on-device engine test caught this; this one keeps it caught.
        val sql = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.EPISODES)).sql
        assertThat(Regex("COALESCE\\(\\s*e\\.[a-zA-Z]+\\s*\\)").containsMatchIn(sql)).isFalse()
        assertThat(sql).contains("e.userRating AS userRating")
        assertThat(sql).contains("e.isLiked AS isLiked")
    }

    @Test
    fun `an episode plan with a list still prefers that list's own row`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, excludedListId = 7),
        ).sql
        assertThat(sql).contains("COALESCE((SELECT i.personalRating FROM custom_list_items i")
        assertThat(sql).contains("i.listId = 7")
    }

    @Test
    fun `a genre rule matches the comma-separated id list and never an unknown genre`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.MOVIES, genreIds = listOf(28)),
        )

        // `,28,` inside `,28,35,` — and a NULL genre list can never match: «صادق» rather than wide.
        assertThat(query.sql).contains(
            "instr(',' || COALESCE(m.genreIds, '') || ',', ',' || ? || ',') > 0",
        )
        // genre + the scope's kind in three branches + its mediaType + the page's LIMIT/OFFSET.
        assertThat(query.argCount).isEqualTo(7)
    }

    @Test
    fun `several genres are ORed and each binds its own id`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.MOVIES, genreIds = listOf(28, 35)),
        )

        // «أي من هذه»: two instr clauses inside one parenthesised OR, never a single ANDed pair.
        assertThat(query.sql).contains(
            "(instr(',' || COALESCE(m.genreIds, '') || ',', ',' || ? || ',') > 0 OR " +
                "instr(',' || COALESCE(m.genreIds, '') || ',', ',' || ? || ',') > 0)",
        )
        // Two genre ids + the scope's kind in three branches + its mediaType + LIMIT/OFFSET.
        assertThat(query.argCount).isEqualTo(8)
    }

    @Test
    fun `the version 3 membership rules bind one value each and stay in the WHERE`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                inLibrary = false,
                memberOfListId = 12,
                ratedWithinDays = 30,
                nowMillis = 1_700_000_000_000L,
            ),
        )

        assertThat(query.sql).contains("NOT (um.mediaId IS NOT NULL)")
        assertThat(query.sql).contains(
            "EXISTS (SELECT 1 FROM custom_list_items i WHERE i.listId = ? " +
                "AND i.itemKey = m.mediaType || ':' || m.mediaId)",
        )
        assertThat(query.sql).contains("um.ratedAt IS NOT NULL AND um.ratedAt >= ?")
        // library has no value of its own (a presence test) + list + window + the kind in three
        // branches + mediaType + LIMIT/OFFSET.
        assertThat(query.argCount).isEqualTo(8)
    }

    @Test
    fun `a show rule filters an episode plan by the show's own id`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, showId = 55),
        )

        assertThat(query.sql).contains("e.showId = ?")
        assertThat(query.argCount).isEqualTo(3)
    }

    @Test
    fun `the cheap rules bind their values and measure windows from the given instant`() {
        val now = 1_700_000_000_000L
        val query = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                maxMyRating = 6.5,
                unratedOnly = true,
                reviewedOnly = true,
                watchedWithinDays = 30,
                addedWithinDays = 7,
                nowMillis = now,
            ),
        )

        assertThat(query.sql).contains("<= ?")
        assertThat(query.sql).contains("IS NULL")
        assertThat(query.sql).contains("NULLIF(um.review, '')")
        // «شوهدت خلال» reads the latest evidence: a completion date or a watched episode (D-C).
        assertThat(query.sql).contains("MAX(COALESCE(um.watchedAt, 0)")
        assertThat(query.sql).contains("MAX(e3.watchedAt)")
        assertThat(query.sql).contains("um.createdAt) >= ?")
        // The kind in three branches, then mediaType, max, two windows and LIMIT/OFFSET: one bound
        // value per rule, nothing else.
        assertThat(query.argCount).isEqualTo(9)
    }

    @Test
    fun `the windows read this list's own watched and added dates like the rows draw`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                excludedListId = 5L,
                watchedWithinDays = 7,
                addedWithinDays = 7,
                nowMillis = 1L,
            ),
        ).sql

        // A date typed on this list's own card counts for its windows, not only for display.
        assertThat(sql).contains("(SELECT i.watchedDate FROM custom_list_items i WHERE i.listId = 5")
        assertThat(sql).contains("(SELECT i.addedAt FROM custom_list_items i WHERE i.listId = 5")
    }

    @Test
    fun `a within-days window starts at the calendar day count back, not a sliding span`() {
        val now = 1_700_000_000_000L
        val plan = SmartListQuery.pagePlan(
            SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                watchedWithinDays = 7,
                nowMillis = now,
            ),
        )
        val zone = java.time.ZoneId.systemDefault()
        val expected = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .minusDays(6)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

        // «خلال 7 أيام» = today plus the six before it, from the start of that day.
        assertThat(plan.args).contains(expected)
        assertThat(plan.args).doesNotContain(now - 7L * 24 * 60 * 60 * 1000)
    }

    @Test
    fun `an episode plan has no added-within rule and reads its own review`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                reviewedOnly = true,
                watchedWithinDays = 7,
                nowMillis = 1L,
            ),
        ).sql

        assertThat(sql).contains("NULLIF(e.review, '')")
        assertThat(sql).contains("e.watchedAt) >= ?")
        // The domain rejects it for episodes; the plan never grows a clause for a date they lack.
        assertThat(sql).doesNotContain("um.createdAt")
    }
}
