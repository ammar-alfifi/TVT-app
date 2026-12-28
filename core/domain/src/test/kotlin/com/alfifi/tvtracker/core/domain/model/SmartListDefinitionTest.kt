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
                watchState = SmartListWatchState.UNWATCHED,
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
                watchState = SmartListWatchState.IN_PROGRESS,
            ),
        )
        assertThat(bad.isValid).isFalse()
        assertThat(bad.conditions.invalidFields(bad.scope)).containsExactly(
            SmartListField.YEAR_FROM,
            SmartListField.YEAR_TO,
            SmartListField.MIN_MY_RATING,
            SmartListField.WATCH_STATE,
        )
    }

    @Test
    fun `each contradiction names the fields it affects`() {
        val unratedAndBound = SmartListConditions(unratedOnly = true, minMyRating = 7.0)
        assertThat(unratedAndBound.contradictions())
            .containsExactly(SmartListField.MIN_MY_RATING, SmartListField.MAX_MY_RATING)

        val floorAboveCeiling = SmartListConditions(minMyRating = 8.0, maxMyRating = 6.0)
        assertThat(floorAboveCeiling.contradictions())
            .containsExactly(SmartListField.MIN_MY_RATING, SmartListField.MAX_MY_RATING)

        val watchedButUnwatched = SmartListConditions(
            watchedWithinDays = 30,
            watchState = SmartListWatchState.UNWATCHED,
        )
        assertThat(watchedButUnwatched.contradictions())
            .containsExactly(SmartListField.WATCHED_WITHIN, SmartListField.WATCH_STATE)

        // «غير مقيّم» and «قيّمتها خلال» are each other's negation too.
        val unratedButRatedRecently = SmartListConditions(unratedOnly = true, ratedWithinDays = 30)
        assertThat(unratedButRatedRecently.contradictions())
            .containsExactly(SmartListField.RATED_WITHIN)

        // Rules that agree contradict nothing.
        val coherent = SmartListConditions(
            minMyRating = 6.0,
            maxMyRating = 9.0,
            watchedWithinDays = 30,
            watchState = SmartListWatchState.WATCHED,
        )
        assertThat(coherent.contradictions()).isEmpty()
    }

    @Test
    fun `unrated with a ceiling is a contradiction, not an invalid field`() {
        // An older saved payload with both must stay a readable smart list (D-E), never become
        // «تحتاج إصلاح»; the editor blocks saving it through contradictions instead.
        val conditions = SmartListConditions(unratedOnly = true, maxMyRating = 6.0)
        assertThat(conditions.invalidFields(SmartListScope.MOVIES)).isEmpty()
        assertThat(conditions.contradictions(SmartListScope.MOVIES))
            .containsExactly(SmartListField.MIN_MY_RATING, SmartListField.MAX_MY_RATING)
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
        assertThat(SmartListSort.PUBLIC_RATING.toViewSort()).isEqualTo(ListSortMode.PUBLIC_RATING)
        assertThat(ListSortMode.PUBLIC_RATING.toSmartSort()).isEqualTo(SmartListSort.PUBLIC_RATING)
        assertThat(SmartListSort.fromRaw("public_rating")).isEqualTo(SmartListSort.PUBLIC_RATING)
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
    fun `year name parts cover the until-only, equal and reversed-range shapes`() {
        fun parts(from: Int?, to: Int?) = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(yearFrom = from, yearTo = to),
        ).nameParts()

        assertThat(parts(from = null, to = 2010)).containsExactly(
            SmartListNamePart.Series,
            SmartListNamePart.YearUntil(2010),
        ).inOrder()
        assertThat(parts(from = 2005, to = 2005)).containsExactly(
            SmartListNamePart.Series,
            SmartListNamePart.Year(2005),
        ).inOrder()
        // A reversed pair is named low-to-high, the same order the migration normalises to.
        assertThat(parts(from = 2016, to = 2000)).containsExactly(
            SmartListNamePart.Series,
            SmartListNamePart.YearRange(2000, 2016),
        ).inOrder()
        assertThat(parts(from = null, to = null)).containsExactly(SmartListNamePart.Series)
    }

    @Test
    fun `a genre rule lives inside one kind and cannot be stored outside it`() {
        val movies = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(genreIds = setOf(28)),
        )
        assertThat(movies.isValid).isTrue()
        assertThat(movies.activeConditionCount).isEqualTo(1)
        assertThat(movies.nameParts()).containsExactly(
            SmartListNamePart.Movies,
            SmartListNamePart.Genres(listOf(28)),
        ).inOrder()

        // A TMDB genre id is per kind: «كل الأعمال» or «حلقات» cannot honour it.
        listOf(SmartListScope.WORKS, SmartListScope.EPISODES).forEach { scope ->
            val invalid = SmartListDefinition(
                scope = scope,
                conditions = SmartListConditions(genreIds = setOf(28)),
            )
            assertThat(invalid.isValid).isFalse()
            assertThat(invalid.conditions.invalidFields(scope)).contains(SmartListField.GENRE)
        }
        // And an id that cannot exist is a typo, not "any genre".
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.SERIES,
                conditions = SmartListConditions(genreIds = setOf(0)),
            ).isValid,
        ).isFalse()
    }

    @Test
    fun `the cheap rules are validated, counted and named`() {
        val conditions = SmartListConditions(
            maxMyRating = 6.5,
            reviewed = true,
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

        // A ceiling and «غير مقيّم» cannot both hold: the form refuses the pair as a contradiction
        // (a legacy row stays readable instead of turning into «تحتاج إصلاح»).
        val unratedAndCeiling = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(maxMyRating = 6.5, unratedOnly = true),
        )
        assertThat(unratedAndCeiling.conditions.invalidFields(SmartListScope.MOVIES)).isEmpty()
        assertThat(unratedAndCeiling.conditions.contradictions(SmartListScope.MOVIES))
            .contains(SmartListField.MAX_MY_RATING)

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

    @Test
    fun `the version 3 rules are validated against the scope that can honour them`() {
        val movies = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(
                genreIds = setOf(28, 35),
                inLibrary = true,
                memberOfListId = 12L,
                ratedWithinDays = 30,
            ),
        )
        assertThat(movies.isValid).isTrue()
        // Five active rules: the genre row counts once however many ids it holds.
        assertThat(movies.activeConditionCount).isEqualTo(4)

        // A show rule is the episode scope's alone; on a works scope the plan would ignore it.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(showId = 55L),
            ).isValid,
        ).isFalse()
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(showId = 55L),
            ).isValid,
        ).isTrue()

        // «أتابعها الآن» is a show being followed, so a film scope cannot carry it.
        listOf(SmartListScope.MOVIES, SmartListScope.EPISODES).forEach { scope ->
            assertThat(
                SmartListDefinition(
                    scope = scope,
                    conditions = SmartListConditions(
                        watchState = SmartListWatchState.IN_PROGRESS,
                    ),
                ).conditions.invalidFields(scope),
            ).contains(SmartListField.WATCH_STATE)
        }
        // A window of zero days and a non-positive list id are typos, never "off".
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(ratedWithinDays = 0, memberOfListId = 0),
            ).conditions.invalidFields(SmartListScope.MOVIES),
        ).containsExactly(SmartListField.RATED_WITHIN, SmartListField.MEMBER_OF_LIST)
    }

    @Test
    fun `not in my library cannot be asked together with a rule that needs the library row`() {
        val outside = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(
                inLibrary = false,
                inWatchlist = true,
            ),
        )
        assertThat(outside.isValid).isTrue()
        assertThat(outside.conditions.contradictions())
            .contains(SmartListField.LIBRARY_MEMBERSHIP)
        // A works list can never have a recent score outside the library (the date lives there).
        val outsideButRatedRecently = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(inLibrary = false, ratedWithinDays = 30),
        )
        assertThat(outsideButRatedRecently.conditions.contradictions(SmartListScope.MOVIES))
            .containsAtLeast(
                SmartListField.LIBRARY_MEMBERSHIP,
                SmartListField.RATED_WITHIN,
            )

        // A plain «ليست في مكتبتي» contradicting nothing is a legal list.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(inLibrary = false),
            ).conditions.contradictions(),
        ).isEmpty()
    }

    @Test
    fun `the version 3 rules each add their own piece to the suggested name`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(
                showId = 55L,
                memberOfListId = 12L,
                ratedWithinDays = 30,
            ),
        )

        // «حلقات Breaking Bad», not «حلقات · حلقات …»: a named show carries the scope's word.
        assertThat(definition.nameParts()).containsExactly(
            SmartListNamePart.OneShow(55L),
            SmartListNamePart.MemberOfList(12L),
            SmartListNamePart.RatedWithin(30),
        ).inOrder()

        // An episode list that names no show still says its scope.
        assertThat(
            SmartListDefinition(scope = SmartListScope.EPISODES).nameParts(),
        ).containsExactly(SmartListNamePart.Episodes)

        val series = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                genreIds = setOf(35, 28),
                inLibrary = false,
                watchState = SmartListWatchState.IN_PROGRESS,
            ),
        )
        // The ids are sorted, so two builds suggest the same name for the same rules.
        assertThat(series.nameParts()).containsAtLeast(
            SmartListNamePart.InProgress,
            SmartListNamePart.Series,
            SmartListNamePart.Genres(listOf(28, 35)),
            SmartListNamePart.NotInLibrary,
        ).inOrder()
    }

    @Test
    fun `watch progress watchlist like and review are independent dimensions`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                watchState = SmartListWatchState.UNWATCHED,
                inWatchlist = true,
                liked = true,
                reviewed = false,
            ),
        )
        assertThat(definition.isValid).isTrue()
        assertThat(definition.activeConditionCount).isEqualTo(4)
        assertThat(definition.nameParts()).containsAtLeast(
            SmartListNamePart.Unwatched,
            SmartListNamePart.Watchlist,
            SmartListNamePart.Liked,
            SmartListNamePart.Unreviewed,
        ).inOrder()

        // A watchlist rule is a works/series rule: an episode has no watchlist row.
        listOf(
            SmartListConditions(inWatchlist = true),
            SmartListConditions(inWatchlist = false),
        ).forEach { conditions ->
            assertThat(
                SmartListDefinition(scope = SmartListScope.EPISODES, conditions = conditions)
                    .conditions.invalidFields(SmartListScope.EPISODES),
            ).containsExactly(SmartListField.WATCHLIST)
        }
        // A like and a review exist on episodes too.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(liked = false, reviewed = true),
            ).isValid,
        ).isTrue()
        // «ليست في مكتبتي» only conflicts with the positive shelf rules, not with their negation.
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(
                    inLibrary = false,
                    inWatchlist = false,
                    liked = false,
                    reviewed = false,
                ),
            ).conditions.contradictions(SmartListScope.MOVIES),
        ).isEmpty()
    }

    @Test
    fun `a season rule lives inside an episode scope and only there`() {
        val episodes = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(seasonNumber = 1),
        )
        assertThat(episodes.isValid).isTrue()
        assertThat(episodes.nameParts()).containsAtLeast(
            SmartListNamePart.Episodes,
            SmartListNamePart.Season(1),
        ).inOrder()

        assertThat(
            SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(seasonNumber = 1),
            ).conditions.invalidFields(SmartListScope.WORKS),
        ).containsExactly(SmartListField.SEASON)
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(seasonNumber = 1000),
            ).conditions.invalidFields(SmartListScope.EPISODES),
        ).containsExactly(SmartListField.SEASON)
        // Season 0 is the specials season, not "off".
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(seasonNumber = 0),
            ).isValid,
        ).isTrue()
    }

    @Test
    fun `imdb ceiling and result limit are validated and named`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.WORKS,
            conditions = SmartListConditions(
                minImdbRating = 9.0,
                maxImdbRating = 9.5,
                limit = 5,
            ),
        )
        assertThat(definition.isValid).isTrue()
        assertThat(definition.activeConditionCount).isEqualTo(3)
        assertThat(definition.nameParts()).containsAtLeast(
            SmartListNamePart.ImdbFloor(9.0),
            SmartListNamePart.ImdbCeiling(9.5),
            SmartListNamePart.Limit(5),
        ).inOrder()

        // A floor above the ceiling is a contradiction, never an empty saved list.
        val inverted = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(minImdbRating = 9.5, maxImdbRating = 9.0),
        )
        assertThat(inverted.conditions.contradictions(SmartListScope.MOVIES))
            .containsExactly(SmartListField.MIN_IMDB, SmartListField.MAX_IMDB)
        // A zero / over-cap limit is a typo, not "everything".
        listOf(0, 1001).forEach { limit ->
            assertThat(
                SmartListDefinition(
                    scope = SmartListScope.MOVIES,
                    conditions = SmartListConditions(limit = limit),
                ).conditions.invalidFields(SmartListScope.MOVIES),
            ).containsExactly(SmartListField.LIMIT)
        }
    }

    @Test
    fun `characters people and seasons validate only the personal rules they carry`() {
        listOf(
            SmartListScope.CHARACTERS to SmartListNamePart.Characters,
            SmartListScope.PERSONS to SmartListNamePart.Persons,
            SmartListScope.SEASONS to SmartListNamePart.Seasons,
        ).forEach { (scope, part) ->
            val valid = SmartListDefinition(
                scope = scope,
                conditions = SmartListConditions(
                    minMyRating = 8.0,
                    maxMyRating = 9.5,
                    liked = true,
                    reviewed = false,
                    addedWithinDays = 30,
                    ratedWithinDays = 7,
                    limit = 5,
                ),
            )
            assertThat(valid.isValid).isTrue()
            assertThat(valid.nameParts()).contains(part)
            // A list-item scope has no work-only columns: those rules are refused, not ignored.
            assertThat(
                SmartListDefinition(
                    scope = scope,
                    conditions = SmartListConditions(
                        yearFrom = 2000,
                        minImdbRating = 8.0,
                        watchState = SmartListWatchState.WATCHED,
                        watchedWithinDays = 7,
                        inLibrary = true,
                    ),
                ).conditions.invalidFields(scope),
            ).containsExactly(
                SmartListField.YEAR_FROM,
                SmartListField.MIN_IMDB,
                SmartListField.WATCH_STATE,
                SmartListField.WATCHED_WITHIN,
                SmartListField.LIBRARY_MEMBERSHIP,
            )
        }
    }

    @Test
    fun `episode scope now accepts its own IMDb range`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(minImdbRating = 9.0, maxImdbRating = 9.5),
        )
        assertThat(definition.isValid).isTrue()
        assertThat(definition.conditions.invalidFields(SmartListScope.EPISODES)).isEmpty()
    }

    @Test
    fun `episodes have no in-library rule and only catalog scopes offer it`() {
        assertThat(SmartListScope.EPISODES.supportsLibrary).isFalse()
        assertThat(SmartListScope.CHARACTERS.supportsLibrary).isFalse()
        assertThat(SmartListScope.PERSONS.supportsLibrary).isFalse()
        assertThat(SmartListScope.SEASONS.supportsLibrary).isFalse()
        assertThat(SmartListScope.WORKS.supportsLibrary).isTrue()
        assertThat(SmartListScope.MOVIES.supportsLibrary).isTrue()
        assertThat(SmartListScope.SERIES.supportsLibrary).isTrue()
        assertThat(SmartListScope.ANIME.supportsLibrary).isTrue()
        assertThat(
            SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(inLibrary = true),
            ).conditions.invalidFields(SmartListScope.EPISODES),
        ).containsExactly(SmartListField.LIBRARY_MEMBERSHIP)
    }
}
