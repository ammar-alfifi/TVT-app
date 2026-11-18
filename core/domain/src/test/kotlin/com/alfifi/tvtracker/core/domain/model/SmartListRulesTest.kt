package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The rule set's own arithmetic: the name it generates and the window it reads.
 *
 * These are the two things the user sees before any query runs, so they are pinned here rather
 * than in the DAO test.
 */
class SmartListRulesTest {

    @Test
    fun `an empty rule set is the whole catalog and says so`() {
        assertThat(SmartListRules.ALL.isWideOpen).isTrue()
        assertThat(SmartListRules.ALL.suggestedName()).isEqualTo("كل الأعمال")
    }

    @Test
    fun `the name lists the rules in a fixed order`() {
        val rules = SmartListRules(
            mediaType = SmartListRules.MEDIA_TYPE_MOVIE,
            yearFrom = 2000,
            yearTo = 2016,
            minImdbRating = 8.0,
        )

        assertThat(rules.suggestedName()).isEqualTo("أفلام · 2000–2016 · IMDb ≥ 8")
    }

    @Test
    fun `a watch state leads the name and a half point stays a half point`() {
        val rules = SmartListRules(
            minUserRating = 7.5,
            status = SmartListStatus.UNWATCHED,
        )

        assertThat(rules.suggestedName()).isEqualTo("لم أشاهدها · تقييمي ≥ 7.5")
    }

    @Test
    fun `a one-sided year range reads as an open bound`() {
        assertThat(SmartListRules(yearFrom = 2010).suggestedName()).isEqualTo("من 2010")
        assertThat(SmartListRules(yearTo = 1999).suggestedName()).isEqualTo("حتى 1999")
        assertThat(SmartListRules(yearFrom = 2005, yearTo = 2005).suggestedName()).isEqualTo("2005")
    }

    @Test
    fun `an episode list is named with the episodes word`() {
        assertThat(
            SmartListRules(
                mediaType = SmartListRules.MEDIA_TYPE_EPISODE,
                status = SmartListStatus.UNWATCHED,
            ).suggestedName(),
        ).isEqualTo("لم أشاهدها · حلقات")
    }

    @Test
    fun `the liked state names the list with the glossary word for a heart`() {
        // «مفضّلة» is a banned synonym: the heart is «أعجبني» everywhere, including a saved name.
        assertThat(SmartListRules(status = SmartListStatus.LIKED).suggestedName())
            .isEqualTo("أعجبني")
    }

    @Test
    fun `a reversed range means the same window`() {
        assertThat(SmartListRules(yearFrom = 2016, yearTo = 2000).yearRange).isEqualTo(2000..2016)
        assertThat(SmartListRules(yearFrom = 2016).yearRange).isEqualTo(2016..2016)
        assertThat(SmartListRules(yearTo = 2016).yearRange).isEqualTo(2016..2016)
        assertThat(SmartListRules.ALL.yearRange).isNull()
    }

    @Test
    fun `an unknown status code falls back to the widest rule`() {
        assertThat(SmartListStatus.fromCode(99)).isEqualTo(SmartListStatus.ANY)
        assertThat(SmartListStatus.fromCode(2)).isEqualTo(SmartListStatus.WATCHED)
    }
}
