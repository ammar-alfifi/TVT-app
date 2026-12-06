package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The behavioural contract of §2.2, independent of Room, JSON and the editor. */
class SmartListDefinitionTest {

    @Test
    fun `empty definition has no active condition`() {
        val definition = SmartListDefinition.ALL
        assertThat(definition.activeConditionCount).isEqualTo(0)
        assertThat(definition.isValid).isTrue()
        assertThat(definition.nameParts()).containsExactly(SmartListNamePart.Everything)
    }

    @Test
    fun `conditions are typed and combine as AND`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(
                yearFrom = 2000,
                yearTo = 2016,
                minImdbRating = 8.0,
                minMyRating = 7.5,
                personalStatus = SmartListPersonalStatus.UNWATCHED,
            ),
        )
        assertThat(definition.activeConditionCount).isEqualTo(5)
        assertThat(definition.isValid).isTrue()
        assertThat(definition.nameParts()).containsExactly(
            SmartListNamePart.Unwatched,
            SmartListNamePart.Movies,
            SmartListNamePart.YearRange(2000, 2016),
            SmartListNamePart.ImdbFloor(8.0),
            SmartListNamePart.MyRatingFloor(7.5),
        ).inOrder()
    }

    @Test
    fun `inclusive boundaries pass validation`() {
        val definition = SmartListDefinition(
            conditions = SmartListConditions(
                yearFrom = SMART_LIST_YEAR_RANGE.first,
                yearTo = SMART_LIST_YEAR_RANGE.last,
                minImdbRating = 0.0,
                minMyRating = 10.0,
            ),
        )
        assertThat(definition.conditions.invalidFields(definition.scope)).isEmpty()
        assertThat(definition.isValid).isTrue()
    }

    @Test
    fun `invalid fields are never silently dropped`() {
        val bad = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(
                yearFrom = 2101,
                yearTo = 2000,
                minImdbRating = 8.0,
                minMyRating = Double.NaN,
                personalStatus = SmartListPersonalStatus.WATCHLIST,
            ),
        )
        assertThat(bad.isValid).isFalse()
        assertThat(bad.conditions.invalidFields(bad.scope)).containsExactly(
            SmartListField.YEAR_FROM,
            SmartListField.YEAR_TO,
            SmartListField.MIN_IMDB,
            SmartListField.MIN_MY_RATING,
            SmartListField.PERSONAL_STATUS,
        )
    }

    @Test
    fun `each contradiction names the fields it affects`() {
        val unratedAndBound = SmartListConditions(unratedOnly = true, minMyRating = 7.0)
        assertThat(unratedAndBound.contradictions(SmartListScope.MOVIES))
            .containsExactly(SmartListField.MIN_MY_RATING, SmartListField.MAX_MY_RATING)

        val floorAboveCeiling = SmartListConditions(minMyRating = 8.0, maxMyRating = 6.0)
        assertThat(floorAboveCeiling.contradictions(SmartListScope.MOVIES))
            .containsExactly(SmartListField.MIN_MY_RATING, SmartListField.MAX_MY_RATING)

        val watchedButUnwatched = SmartListConditions(
            watchedWithinDays = 30,
            personalStatus = SmartListPersonalStatus.UNWATCHED,
        )
        assertThat(watchedButUnwatched.contradictions(SmartListScope.MOVIES))
            .containsExactly(SmartListField.WATCHED_WITHIN, SmartListField.PERSONAL_STATUS)

        // Rules that agree contradict nothing.
        val coherent = SmartListConditions(
            minMyRating = 6.0,
            maxMyRating = 9.0,
            watchedWithinDays = 30,
            personalStatus = SmartListPersonalStatus.WATCHED,
        )
        assertThat(coherent.contradictions(SmartListScope.MOVIES)).isEmpty()
    }

    @Test
    fun `migration normalises only a reversed imported year pair`() {
        val reversed = SmartListDefinition(
            schemaVersion = 0,
            conditions = SmartListConditions(yearFrom = 2016, yearTo = 2000),
        )
        val normalised = reversed.withOrderedYears()
        assertThat(normalised.conditions.yearFrom).isEqualTo(2000)
        assertThat(normalised.conditions.yearTo).isEqualTo(2016)
        assertThat(normalised.conditions.minImdbRating).isNull()
        assertThat(normalised.withOrderedYears().withOrderedYears()).isEqualTo(normalised)
    }

    @Test
    fun `work and episode identities never collide`() {
        val movie = SmartListTarget.Work("movie", 42)
        val series = SmartListTarget.Work("tv", 42)
        val episode = SmartListTarget.Episode("tv", 42, 1, 4)
        assertThat(movie.key).isEqualTo("movie:42")
        assertThat(series.key).isEqualTo("tv:42")
        assertThat(episode.key).isEqualTo("tv:42:s1:e4")
        assertThat(SmartListTarget.fromKey(episode.key)).isEqualTo(episode)
        assertThat(SmartListTarget.fromKey(series.key)).isEqualTo(series)
        assertThat(SmartListTarget.fromKey("episode:42")).isNull()
    }

    @Test
    fun `manual sort is not a smart sort`() {
        assertThat(ListSortMode.MANUAL.toSmartSort()).isNull()
        assertThat(SmartListSort.YEAR.toViewSort()).isEqualTo(ListSortMode.YEAR)
        assertThat(SmartListSort.fromRaw("missing")).isEqualTo(SmartListSort.RELEVANCE)
    }

    @Test
    fun `name parts contain no UI text`() {
        val parts = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(yearFrom = 2005),
        ).nameParts()
        assertThat(parts).containsExactly(
            SmartListNamePart.Series,
            SmartListNamePart.YearFrom(2005),
        ).inOrder()
        assertThat(parts.joinToString { it.toString() }).doesNotContain("فيلم")
    }

    @Test
    fun `a genre rule lives inside one kind and cannot be stored outside it`() {
        val movies = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(genreId = 28),
        )
        assertThat(movies.isValid).isTrue()
        assertThat(movies.activeConditionCount).isEqualTo(1)
        assertThat(movies.nameParts()).containsExactly(
            SmartListNamePart.Movies,
            SmartListNamePart.Genre(28),
        ).inOrder()

        // A TMDB genre id is per kind: «كل الأعمال» or «حلقات» cannot honour it.
        listOf(SmartListScope.WORKS, SmartListScope.EPISODES).forEach { scope ->
            val invalid = SmartListDefinition(
                scope = scope,
                conditions = SmartListConditions(genreId = 28),
            )
            assertThat(invalid.isValid).isFalse()
            assertThat(invalid.conditions.invalidFields(scope)).contains(SmartListField.GENRE)
        }
        // And an id that cannot exist is a typo, not "any genre".
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.SERIES,
                conditions = SmartListConditions(genreId = 0),
            ).isValid,
        ).isFalse()
    }

    @Test
    fun `the cheap rules are validated, counted and named`() {
        val conditions = SmartListConditions(
            maxMyRating = 6.5,
            reviewedOnly = true,
            watchedWithinDays = 30,
        )
        val definition = SmartListDefinition(scope = SmartListScope.MOVIES, conditions = conditions)

        assertThat(definition.isValid).isTrue()
        assertThat(definition.activeConditionCount).isEqualTo(3)
        assertThat(definition.nameParts()).containsAtLeast(
            SmartListNamePart.MyRatingCeiling(6.5),
            SmartListNamePart.Reviewed,
            SmartListNamePart.WatchedWithin(30),
        )
        // «غير مقيّم» is its own rule and has its own word in a suggested name.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(unratedOnly = true, addedWithinDays = 7),
            ).nameParts(),
        ).containsAtLeast(SmartListNamePart.Unrated, SmartListNamePart.AddedWithin(7))

        // A ceiling and «غير مقيّم» cannot both hold: the form refuses the pair.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(maxMyRating = 6.5, unratedOnly = true),
            ).conditions.invalidFields(SmartListScope.MOVIES),
        ).contains(SmartListField.MAX_MY_RATING)

        // A window of zero days is a typo, not "everything watched today".
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(watchedWithinDays = 0),
            ).isValid,
        ).isFalse()
        // Episodes have no «added» date: the rule cannot be stored for them.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(addedWithinDays = 7),
            ).conditions.invalidFields(SmartListScope.EPISODES),
        ).containsExactly(SmartListField.ADDED_WITHIN)
    }
}
