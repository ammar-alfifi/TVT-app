package com.alfifi.tvtracker.core.database

import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The single plan: every projection comes from one body with bound values. */
@Suppress("LargeClass")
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
            watchState = SmartListWatchState.UNWATCHED,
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
    fun `an episode IMDb rule uses the episode's own cached score range`() {
        val plan = SmartListQuery.pagePlan(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                minImdb = 9.0,
                maxImdb = 9.5,
            ),
        )
        assertThat(plan.sql).contains("er.rating IS NOT NULL AND er.rating >= ?")
        assertThat(plan.sql).contains("er.rating IS NOT NULL AND er.rating <= ?")
        assertThat(plan.args).containsExactly(9.0, 9.5, 200L, 0L).inOrder()
        // An IMDb rule is refused on a scope that has no IMDb column at all.
        assertThat(
            runCatching {
                SmartListQuery.page(
                    SmartListQuery.Params(scope = SmartListScope.CHARACTERS, minImdb = 8.0),
                )
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `episodes have their own identity, status and year source`() {
        val query = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                liked = true,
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
                reviewed = true,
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
        assertThat(query.sql).contains("COALESCE(NULL, um.ratedAt) IS NOT NULL")
        assertThat(query.sql).contains("COALESCE(NULL, um.ratedAt) >= ?")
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
                reviewed = true,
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
                ratedWithinDays = 7,
                nowMillis = 1L,
            ),
        ).sql

        // A date typed on this list's own card counts for its windows, not only for display.
        assertThat(sql).contains("(SELECT i.watchedDate FROM custom_list_items i WHERE i.listId = 5")
        assertThat(sql).contains("(SELECT i.addedAt FROM custom_list_items i WHERE i.listId = 5")
        assertThat(sql).contains("(SELECT i.ratedAt FROM custom_list_items i WHERE i.listId = 5")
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
                reviewed = true,
                watchedWithinDays = 7,
                nowMillis = 1L,
            ),
        ).sql

        assertThat(sql).contains("NULLIF(e.review, '')")
        assertThat(sql).contains("e.watchedAt) >= ?")
        // The domain rejects it for episodes; the plan never grows a clause for a date they lack.
        assertThat(sql).doesNotContain("um.createdAt")
    }

    @Test
    fun `anime only binds JP and ja, and an episode scope rejects it`() {
        val plan = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.MOVIES, animeOnly = true),
        )

        assertThat(plan.sql).contains(
            "(instr(',' || COALESCE(m.genreIds, '') || ',', ',16,') > 0 " +
                "AND (instr(',' || COALESCE(m.originCountries, '') || ',', ',' || ? || ',') > 0 " +
                "OR m.originalLanguage = ?))",
        )
        assertThat(plan.sql).contains("m.mediaType = 'tv'")
        // The kind in three branches, then mediaType + anime (JP/ja adds two args), LIMIT/OFFSET.
        assertThat(plan.args).containsExactly(
            "movie",
            "movie",
            "movie",
            "movie",
            "JP",
            "ja",
            200L,
            0L,
        ).inOrder()
        assertThat(
            runCatching {
                SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.EPISODES, animeOnly = true))
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `hide adult can be turned off, and an episode scope reads the show flag`() {
        val worksOff = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.WORKS, hideAdult = false),
        ).sql
        assertThat(worksOff).doesNotContain("COALESCE(m.isAdult, 0) = 0")

        val episodesOn = SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.EPISODES)).sql
        assertThat(episodesOn).contains("COALESCE(s.isAdult, 0) = 0")
        val episodesOff = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, hideAdult = false),
        ).sql
        assertThat(episodesOff).doesNotContain("COALESCE(s.isAdult, 0) = 0")
    }

    @Test
    fun `work watch state watchlist like and review translate to their clauses`() {
        fun normalized(
            watchState: SmartListWatchState = SmartListWatchState.ANY,
            inWatchlist: Boolean? = null,
            liked: Boolean? = null,
            reviewed: Boolean? = null,
            listId: Long? = null,
        ): String =
            SmartListQuery.page(
                SmartListQuery.Params(
                    scope = SmartListScope.WORKS,
                    watchState = watchState,
                    inWatchlist = inWatchlist,
                    liked = liked,
                    reviewed = reviewed,
                    excludedListId = listId,
                ),
            ).sql.replace(Regex("\\s+"), " ")

        assertThat(normalized(watchState = SmartListWatchState.WATCHED)).contains(
            "(um.isWatched = 1 OR EXISTS (SELECT 1 FROM episodes e2 WHERE e2.showId = m.mediaId " +
                "AND e2.mediaType = m.mediaType AND e2.isWatched = 1) )",
        )
        assertThat(normalized(watchState = SmartListWatchState.IN_PROGRESS)).contains(
            "EXISTS (SELECT 1 FROM episodes e2 WHERE e2.showId = m.mediaId " +
                "AND e2.mediaType = m.mediaType AND e2.isWatched = 1) " +
                "AND COALESCE(um.isWatched, 0) = 0",
        )
        assertThat(normalized(inWatchlist = true)).contains(
            "COALESCE(um.isInWatchlist, 0) = 1",
        )
        assertThat(normalized(inWatchlist = false)).contains(
            "COALESCE(um.isInWatchlist, 0) = 0",
        )
        // The like of this list's own row is the one the rule reads, like the score and the note.
        assertThat(normalized(liked = true, listId = 9)).contains(
            "COALESCE((SELECT i.isLiked FROM custom_list_items i WHERE i.listId = 9 " +
                "AND i.itemKey = m.mediaType || ':' || m.mediaId), um.isLiked, 0) = 1",
        )
        assertThat(normalized(reviewed = false)).contains(
            "COALESCE(NULLIF(NULL, ''), NULLIF(um.review, '')) IS NULL",
        )
    }

    @Test
    fun `episode watch states translate and the watchlist rule is refused there`() {
        val expected = mapOf(
            SmartListWatchState.UNWATCHED to "e.isWatched = 0",
            SmartListWatchState.WATCHED to "e.isWatched = 1",
            SmartListWatchState.IN_PROGRESS to "1 = 0",
        )
        expected.forEach { (status, clause) ->
            val sql = SmartListQuery.page(
                SmartListQuery.Params(scope = SmartListScope.EPISODES, watchState = status),
            ).sql
            assertThat(sql).contains(clause)
        }
        assertThat(
            runCatching {
                SmartListQuery.page(
                    SmartListQuery.Params(scope = SmartListScope.EPISODES, inWatchlist = true),
                )
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
        // An episode season is a bound value; the works scope rejects it.
        val season = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, seasonNumber = 2),
        )
        assertThat(season.sql).contains("e.season = ?")
        assertThat(season.args).containsExactly(2L, 200L, 0L).inOrder()
        assertThat(
            runCatching {
                SmartListQuery.page(
                    SmartListQuery.Params(scope = SmartListScope.WORKS, seasonNumber = 2),
                )
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `relevance year and added sorts keep the identity tie-break`() {
        fun works(sort: SmartListSort): String =
            SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS, sort = sort)).sql
        assertThat(works(SmartListSort.RELEVANCE)).contains(
            "ORDER BY (m.imdbRating IS NULL), m.imdbRating DESC, m.releaseDate DESC, " +
                "m.mediaType, m.mediaId ASC",
        )
        assertThat(works(SmartListSort.YEAR)).contains(
            "ORDER BY m.releaseDate DESC, m.mediaType, m.mediaId ASC",
        )
        assertThat(works(SmartListSort.ADDED)).contains(
            "ORDER BY COALESCE(NULL, um.createdAt, 0) DESC, m.mediaType, m.mediaId ASC",
        )
        assertThat(works(SmartListSort.PUBLIC_RATING)).contains(
            "ORDER BY (m.imdbRating IS NULL), m.imdbRating DESC, m.mediaType, m.mediaId ASC",
        )

        fun episodes(sort: SmartListSort): String =
            SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.EPISODES, sort = sort)).sql
        assertThat(episodes(SmartListSort.RELEVANCE)).contains(
            "ORDER BY (er.rating IS NULL), er.rating DESC, s.releaseDate DESC, " +
                "e.mediaType, e.showId, e.season, e.episode ASC",
        )
        assertThat(episodes(SmartListSort.ADDED)).contains(
            "ORDER BY COALESCE(e.watchedAt, 0) DESC, e.mediaType, e.showId, e.season, e.episode ASC",
        )
        assertThat(episodes(SmartListSort.NAME)).contains(
            "ORDER BY title COLLATE NOCASE ASC, e.mediaType, e.showId, e.season, e.episode ASC",
        )
        assertThat(episodes(SmartListSort.PUBLIC_RATING)).contains(
            "ORDER BY (er.rating IS NULL), er.rating DESC, " +
                "e.mediaType, e.showId, e.season, e.episode ASC",
        )
    }

    @Test
    fun `a minimum my-rating rule binds its floor for works and episodes`() {
        val works = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.MOVIES, minMyRating = 7.0),
        )
        assertThat(works.sql).contains(">= ?")
        assertThat(works.args).containsExactly("movie", "movie", "movie", "movie", 7.0, 200L, 0L).inOrder()

        val episodes = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, minMyRating = 7.0),
        )
        assertThat(episodes.sql).contains("e.userRating IS NOT NULL AND e.userRating >= ?")
        assertThat(episodes.args).containsExactly(7.0, 200L, 0L).inOrder()
    }

    @Test
    fun `in library reads a presence test for works and episodes are always library-only`() {
        val works = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.WORKS, inLibrary = true),
        ).sql
        assertThat(works).contains("um.mediaId IS NOT NULL")
        assertThat(works).doesNotContain("NOT (um.mediaId IS NOT NULL)")

        val present = "EXISTS (SELECT 1 FROM user_media um2 WHERE um2.mediaType = e.mediaType " +
            "AND um2.mediaId = e.showId)"
        val episodes = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.EPISODES),
        ).sql
        assertThat(episodes).contains(present)
        listOf(true, false).forEach { inLibrary ->
            assertThat(
                runCatching {
                    SmartListQuery.page(
                        SmartListQuery.Params(scope = SmartListScope.EPISODES, inLibrary = inLibrary),
                    )
                }.exceptionOrNull(),
            ).isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `a legacy anime-only series list still includes anime series`() {
        val plain = SmartListQuery.pagePlan(SmartListQuery.Params(scope = SmartListScope.SERIES))
        assertThat(plain.sql).contains("COALESCE((instr(',' || COALESCE(m.genreIds, '')")

        val legacy = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.SERIES, animeOnly = true),
        )
        assertThat(legacy.sql).doesNotContain("COALESCE((instr")
        assertThat(legacy.sql).contains("m.mediaType = 'tv' AND (instr(',' || COALESCE(m.genreIds, '')")
        assertThat(legacy.args).containsExactly(
            "tv",
            "tv",
            "tv",
            "tv",
            "JP",
            "ja",
            200L,
            0L,
        ).inOrder()
    }

    @Test
    fun `a show rule is rejected outside an episode scope`() {
        assertThat(
            runCatching {
                SmartListQuery.page(SmartListQuery.Params(scope = SmartListScope.WORKS, showId = 55))
            }.exceptionOrNull(),
        ).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `preview plan duplicates the bound values and page plan appends the window`() {
        val params = SmartListQuery.Params(
            scope = SmartListScope.MOVIES,
            yearFrom = 2000,
            yearTo = 2010,
            minImdb = 8.0,
            offset = 20,
            limit = 50,
        )
        val page = SmartListQuery.pagePlan(params)
        val preview = SmartListQuery.previewPlan(params)

        assertThat(page.args.subList(0, 7)).isEqualTo(
            listOf("movie", "movie", "movie", "movie", 2000L, 2010L, 8.0),
        )
        assertThat(page.args.subList(7, 9)).isEqualTo(listOf(50L, 20L))
        assertThat(preview.args.size).isEqualTo(14)
        assertThat(preview.args.subList(0, 7)).isEqualTo(page.args.subList(0, 7))
        assertThat(preview.args.subList(7, 14)).isEqualTo(page.args.subList(0, 7))
        assertThat(preview.sql).contains("AS itemCount")
        assertThat(preview.sql).contains("LIMIT 1")
    }

    @Test
    fun `exclusions and membership use the scope's own target key`() {
        val work = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.WORKS, excludedListId = 3),
        ).sql
        assertThat(work).contains("x.targetKey = m.mediaType || ':' || m.mediaId)")

        val episodeExclusion = SmartListQuery.page(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, excludedListId = 3),
        ).sql
        assertThat(episodeExclusion).contains(
            "NOT EXISTS (SELECT 1 FROM smart_list_exclusions x WHERE x.listId = ? " +
                "AND x.targetKey = e.mediaType || ':' || e.showId || ':s' || e.season || ':e' || e.episode)",
        )

        val episodeMember = SmartListQuery.pagePlan(
            SmartListQuery.Params(scope = SmartListScope.EPISODES, memberOfListId = 12),
        )
        assertThat(episodeMember.sql).contains(
            "EXISTS (SELECT 1 FROM custom_list_items i WHERE i.listId = ? " +
                "AND i.itemKey = e.mediaType || ':' || e.showId || ':s' || e.season || ':e' || e.episode)",
        )
        assertThat(episodeMember.args).containsExactly(12L, 200L, 0L).inOrder()
    }

    @Test
    fun `an episode rated window reads the episode rated date`() {
        val sql = SmartListQuery.page(
            SmartListQuery.Params(
                scope = SmartListScope.EPISODES,
                ratedWithinDays = 30,
                nowMillis = 1_700_000_000_000L,
            ),
        ).sql

        assertThat(sql).contains("COALESCE(NULL, e.ratedAt) IS NOT NULL")
        assertThat(sql).contains("COALESCE(NULL, e.ratedAt) >= ?")
        assertThat(sql).doesNotContain("um.ratedAt")
    }

    @Test
    fun `the revision sql counts every table the plan reads`() {
        listOf(
            "browse_items",
            "user_media",
            "episodes",
            "custom_list_items",
            "smart_list_exclusions",
            "smart_list_definitions",
        ).forEach { table ->
            assertThat(SmartListQuery.REVISION_SQL).contains("FROM $table")
        }
    }

    @Test
    fun `a characters plan reads manual character rows with their own key and profile image`() {
        val plan = SmartListQuery.pagePlan(
            SmartListQuery.Params(
                scope = SmartListScope.CHARACTERS,
                minMyRating = 9.0,
                maxMyRating = 9.5,
                limit = 5,
                sort = SmartListSort.RATING,
                excludedListId = 7,
            ),
        )
        assertThat(plan.sql).contains("FROM (")
        assertThat(plan.sql).contains("FROM custom_list_items")
        assertThat(plan.sql).contains("WHERE itemType = ?")
        assertThat(plan.sql).contains("'character' AS mediaType")
        assertThat(plan.sql).contains("mi.itemKey AS itemKey")
        assertThat(plan.sql).contains("mi.imageKind AS imageKind")
        assertThat(plan.sql).contains("i.listId = 7 AND i.itemKey = mi.itemKey")
        assertThat(plan.sql).contains("ORDER BY (COALESCE((SELECT i.personalRating")
        assertThat(plan.sql).contains("mi.itemKey ASC")
        // personal rating floor/ceiling + excluded list + itemType + LIMIT/OFFSET.
        assertThat(plan.args).contains("character")
        assertThat(plan.sql).doesNotContain("JOIN user_media")
    }

    @Test
    fun `list-item scopes reject rules they have no column for`() {
        listOf(
            SmartListQuery.Params(scope = SmartListScope.CHARACTERS, yearFrom = 2000) to "year",
            SmartListQuery.Params(scope = SmartListScope.SEASONS, genreIds = listOf(28)) to "genre",
            SmartListQuery.Params(scope = SmartListScope.CHARACTERS, inLibrary = true) to "library",
            SmartListQuery.Params(
                scope = SmartListScope.CHARACTERS,
                watchState = SmartListWatchState.WATCHED,
            ) to "watch",
        ).forEach { (params, _) ->
            assertThat(runCatching { SmartListQuery.page(params) }.exceptionOrNull())
                .isInstanceOf(IllegalArgumentException::class.java)
        }
    }
}
