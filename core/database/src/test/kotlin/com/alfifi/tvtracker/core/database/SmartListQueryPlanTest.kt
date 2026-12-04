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
        assertThat(query.argCount).isEqualTo(6)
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
        assertThat(rows.sql).contains("ORDER BY title COLLATE NOCASE ASC, m.mediaId ASC")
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
        assertThat(query.sql).contains("e.isLiked = 1")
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
}
