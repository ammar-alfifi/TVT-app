package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The rule set's own arithmetic: the language-free parts of its suggested name, and the window it
 * reads. The localized text lives in the library module's resources (BUG-03), so what is pinned
 * here is the part order and the values, not the Arabic wording.
 */
class SmartListRulesTest {

    @Test
    fun `an empty rule set is the whole catalog and says so`() {
        assertThat(SmartListRules.ALL.isWideOpen).isTrue()
        assertThat(SmartListRules.ALL.nameParts()).containsExactly(SmartListNamePart.Everything)
    }

    @Test
    fun `the name lists the rules in a fixed order`() {
        val rules = SmartListRules(
            mediaType = SmartListRules.MEDIA_TYPE_MOVIE,
            yearFrom = 2000,
            yearTo = 2016,
            minImdbRating = 8.0,
        )

        assertThat(rules.nameParts()).containsExactly(
            SmartListNamePart.Movies,
            SmartListNamePart.YearRange(2000, 2016),
            SmartListNamePart.ImdbFloor(8.0),
        ).inOrder()
    }

    @Test
    fun `a watch state leads the name and a half point stays a half point`() {
        val rules = SmartListRules(
            minUserRating = 7.5,
            status = SmartListStatus.UNWATCHED,
        )

        assertThat(rules.nameParts()).containsExactly(
            SmartListNamePart.Unwatched,
            SmartListNamePart.MyRatingFloor(7.5),
        ).inOrder()
    }

    @Test
    fun `a one-sided year range reads as an open bound`() {
        assertThat(SmartListRules(yearFrom = 2010).nameParts())
            .containsExactly(SmartListNamePart.YearFrom(2010))
        assertThat(SmartListRules(yearTo = 1999).nameParts())
            .containsExactly(SmartListNamePart.YearUntil(1999))
        assertThat(SmartListRules(yearFrom = 2005, yearTo = 2005).nameParts())
            .containsExactly(SmartListNamePart.Year(2005))
    }

    @Test
    fun `an episode list is named with the episodes word`() {
        assertThat(
            SmartListRules(
                mediaType = SmartListRules.MEDIA_TYPE_EPISODE,
                status = SmartListStatus.UNWATCHED,
            ).nameParts(),
        ).containsExactly(
            SmartListNamePart.Unwatched,
            SmartListNamePart.Episodes,
        ).inOrder()
    }

    @Test
    fun `the liked state leads the parts`() {
        assertThat(SmartListRules(status = SmartListStatus.LIKED).nameParts())
            .containsExactly(SmartListNamePart.Liked)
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
