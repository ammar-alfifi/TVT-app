package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The two questions a catalog fetch asks before it touches the network: *may* this definition be
 * fetched, and *what* may TMDB be asked for. Both are silent when wrong — an unfetchable list simply
 * never fills, and a mistranslated year filters nothing without failing.
 */
class SmartListCatalogRulesTest {

    @Test
    fun `episodes and the rules the device owns are not fetched`() {
        fun definition(
            scope: SmartListScope = SmartListScope.WORKS,
            conditions: SmartListConditions = SmartListConditions(),
        ) = SmartListDefinition(scope = scope, conditions = conditions)

        // Episodes are never discovered, and these three rules live in the user's own store.
        assertThat(SmartListCatalogRules.supports(definition(scope = SmartListScope.EPISODES))).isFalse()
        assertThat(
            SmartListCatalogRules.supports(definition(conditions = SmartListConditions(minMyRating = 7.0))),
        ).isFalse()
        assertThat(
            SmartListCatalogRules.supports(
                definition(conditions = SmartListConditions(inWatchlist = true)),
            ),
        ).isFalse()
        assertThat(
            SmartListCatalogRules.supports(
                definition(conditions = SmartListConditions(liked = true)),
            ),
        ).isFalse()
        assertThat(
            SmartListCatalogRules.supports(
                definition(conditions = SmartListConditions(watchState = SmartListWatchState.WATCHED)),
            ),
        ).isFalse()
    }

    @Test
    fun `any of the three scopes with a fetchable status is fetched`() {
        SmartListScope.entries
            .filter { it.supportsCatalog }
            .forEach { scope ->
                listOf(SmartListWatchState.ANY, SmartListWatchState.UNWATCHED).forEach { status ->
                    val definition = SmartListDefinition(
                        scope = scope,
                        conditions = SmartListConditions(watchState = status),
                    )
                    assertThat(SmartListCatalogRules.supports(definition)).isTrue()
                }
            }
    }

    @Test
    fun `one year asks for that year, on the kind's own parameter`() {
        val conditions = SmartListConditions(yearFrom = 2015, yearTo = 2015)

        val movie = SmartListCatalogRules.discoverParams(conditions, MediaKind.MOVIE)
        assertThat(movie.releaseYear).isEqualTo(2015)
        assertThat(movie.airYear).isNull()
        assertThat(movie.releaseDateGte).isNull()

        val series = SmartListCatalogRules.discoverParams(conditions, MediaKind.SERIES)
        assertThat(series.airYear).isEqualTo(2015)
        assertThat(series.releaseYear).isNull()
        assertThat(series.firstAirDateGte).isNull()
    }

    @Test
    fun `a range asks for its floor and leaves the ceiling to the query`() {
        val conditions = SmartListConditions(yearFrom = 2010, yearTo = 2020)

        val movie = SmartListCatalogRules.discoverParams(conditions, MediaKind.MOVIE)
        assertThat(movie.releaseYear).isNull()
        assertThat(movie.releaseDateGte).isEqualTo("2010-01-01")

        val series = SmartListCatalogRules.discoverParams(conditions, MediaKind.SERIES)
        assertThat(series.firstAirDateGte).isEqualTo("2010-01-01")
        assertThat(series.airYear).isNull()
    }

    @Test
    fun `a ceiling alone sends no filter at all`() {
        val conditions = SmartListConditions(yearTo = 2000)

        val movie = SmartListCatalogRules.discoverParams(conditions, MediaKind.MOVIE)
        val series = SmartListCatalogRules.discoverParams(conditions, MediaKind.SERIES)

        // The proxy forwards no `*.lte`; filtering in SQL is the one place it can happen.
        assertThat(movie).isEqualTo(DiscoverParams())
        assertThat(series).isEqualTo(DiscoverParams())
    }

    @Test
    fun `no years sends no filter`() {
        assertThat(
            SmartListCatalogRules.discoverParams(SmartListConditions(), MediaKind.MOVIE),
        ).isEqualTo(DiscoverParams())
    }

    @Test
    fun `each definition gets its own stable label, never colliding with a browse feed`() {
        val first = SmartListCatalogRules.labelFor(
            SmartListDefinition(scope = SmartListScope.MOVIES),
        )
        val second = SmartListCatalogRules.labelFor(
            SmartListDefinition(scope = SmartListScope.SERIES),
        )

        assertThat(first).startsWith("smart|")
        assertThat(first).isEqualTo(
            SmartListCatalogRules.labelFor(SmartListDefinition(scope = SmartListScope.MOVIES)),
        )
        assertThat(first).isNotEqualTo(second)
        // Distinct definitions never share stored rows.
        assertThat(first).matches("smart\\|[0-9a-f]{16}\\|v=3")
    }

    @Test
    fun `every rule a fetched row cannot carry blocks the fetch`() {
        // A fetched row is a bare catalog work: no library row, no list row, no watch date.
        listOf(
            SmartListConditions(minMyRating = 7.0),
            SmartListConditions(maxMyRating = 6.0),
            SmartListConditions(reviewed = true),
            SmartListConditions(watchedWithinDays = 30),
            SmartListConditions(addedWithinDays = 30),
        ).forEach { conditions ->
            assertThat(
                SmartListCatalogRules.supports(SmartListDefinition(conditions = conditions)),
            ).isFalse()
        }
        // A personal status the library alone knows blocks it too, for the same reason.
        assertThat(
            SmartListCatalogRules.supports(
                SmartListDefinition(
                    conditions = SmartListConditions(watchState = SmartListWatchState.WATCHED),
                ),
            ),
        ).isFalse()
    }

    @Test
    fun `unrated only is still fetched because a fetched row has no score of mine`() {
        assertThat(
            SmartListCatalogRules.supports(SmartListDefinition(conditions = SmartListConditions(unratedOnly = true))),
        ).isTrue()
    }

    @Test
    fun `a personal rule does not change the label, a different fetch does`() {
        val movies = SmartListDefinition(scope = SmartListScope.MOVIES)
        // A rule the device answers itself: it filters the page, it does not change the page.
        val sameFetch = movies.copy(conditions = movies.conditions.copy(minMyRating = 7.5))
        val otherScope = SmartListDefinition(scope = SmartListScope.SERIES)
        val otherYear = movies.copy(conditions = movies.conditions.copy(yearFrom = 2015, yearTo = 2015))
        val otherGenre = movies.copy(conditions = movies.conditions.copy(genreIds = setOf(28)))

        // The store holds pages TMDB handed back; a rule that filters them later must not orphan it.
        assertThat(SmartListCatalogRules.labelFor(sameFetch))
            .isEqualTo(SmartListCatalogRules.labelFor(movies))
        assertThat(SmartListCatalogRules.labelFor(otherScope))
            .isNotEqualTo(SmartListCatalogRules.labelFor(movies))
        assertThat(SmartListCatalogRules.labelFor(otherYear))
            .isNotEqualTo(SmartListCatalogRules.labelFor(movies))
        assertThat(SmartListCatalogRules.labelFor(otherGenre))
            .isNotEqualTo(SmartListCatalogRules.labelFor(movies))
        assertThat(SmartListCatalogRules.labelFor(movies)).doesNotContain("browse|")
    }

    @Test
    fun `the scopes map to the kinds tmdb knows`() {
        assertThat(SmartListCatalogRules.kindsOf(SmartListScope.MOVIES))
            .containsExactly(MediaKind.MOVIE)
        assertThat(SmartListCatalogRules.kindsOf(SmartListScope.SERIES))
            .containsExactly(MediaKind.SERIES)
        assertThat(SmartListCatalogRules.kindsOf(SmartListScope.WORKS))
            .containsExactly(MediaKind.MOVIE, MediaKind.SERIES)
            .inOrder()
        assertThat(SmartListCatalogRules.kindsOf(SmartListScope.EPISODES)).isEmpty()
    }

    @Test
    fun `each order asks tmdb for what it can actually sort by`() {
        // Relevance is TMDB's own top-rated order, with a vote floor so a ten-vote film is not
        // lifted above a thousand-vote one.
        assertThat(SmartListCatalogRules.order(MediaKind.MOVIE, SmartListSort.RELEVANCE))
            .isEqualTo(DiscoverOrder("vote_average.desc", SmartListCatalogRules.MIN_RELEVANCE_VOTES))
        assertThat(SmartListCatalogRules.order(MediaKind.MOVIE, SmartListSort.PUBLIC_RATING))
            .isEqualTo(DiscoverOrder("vote_average.desc", SmartListCatalogRules.MIN_RELEVANCE_VOTES))
        assertThat(SmartListCatalogRules.order(MediaKind.SERIES, SmartListSort.PUBLIC_RATING))
            .isEqualTo(DiscoverOrder("vote_average.desc", SmartListCatalogRules.MIN_RELEVANCE_VOTES))
        // Newest, on the kind's own date parameter.
        assertThat(SmartListCatalogRules.order(MediaKind.MOVIE, SmartListSort.YEAR).sortBy)
            .isEqualTo("primary_release_date.desc")
        assertThat(SmartListCatalogRules.order(MediaKind.SERIES, SmartListSort.YEAR).sortBy)
            .isEqualTo("first_air_date.desc")
        // A local order (my score, the added date, the title) cannot be asked of TMDB.
        listOf(SmartListSort.NAME, SmartListSort.ADDED, SmartListSort.RATING).forEach { sort ->
            assertThat(SmartListCatalogRules.order(MediaKind.MOVIE, sort))
                .isEqualTo(DiscoverOrder("popularity.desc"))
        }
    }

    @Test
    fun `the order is part of the label, so two orders never share a stored page`() {
        val movies = SmartListDefinition(scope = SmartListScope.MOVIES)

        assertThat(SmartListCatalogRules.labelFor(movies, SmartListSort.NAME))
            .isNotEqualTo(SmartListCatalogRules.labelFor(movies, SmartListSort.RELEVANCE))
        assertThat(SmartListCatalogRules.labelFor(movies, SmartListSort.NAME))
            .isEqualTo(SmartListCatalogRules.labelFor(movies, SmartListSort.NAME))
    }

    @Test
    fun `a genre rule narrows the fetch to the same genre the query filters on`() {
        val conditions = SmartListConditions(genreIds = setOf(28))

        val movie = SmartListCatalogRules.discoverParams(conditions, MediaKind.MOVIE)
        assertThat(movie.withGenres).isEqualTo("28")
        // No genre rule: nothing is sent, so the proxy is not asked to filter by nothing.
        assertThat(SmartListCatalogRules.discoverParams(SmartListConditions(), MediaKind.MOVIE).withGenres)
            .isNull()
    }

    @Test
    fun `an anime-only rule fetches genre 16 alone on both sides of its OR`() {
        val conditions = SmartListConditions(genreIds = setOf(28), animeOnly = true)

        val variants = SmartListCatalogRules.discoverVariants(conditions, MediaKind.SERIES)
        // 16 alone: OR-ing the action genre in would fill the fetched page with rows the
        // SQL rule (16 AND anime AND action) then discards.
        assertThat(variants).hasSize(2)
        assertThat(variants.map { it.withGenres }).containsExactly("16", "16")
        // TMDB ANDs origin and language, while the SQL rule accepts either: two calls are needed.
        assertThat(variants.map { it.withOriginCountry to it.withOriginalLanguage })
            .containsExactly("JP" to null, null to "ja")
            .inOrder()
        assertThat(SmartListCatalogRules.discoverParams(conditions, MediaKind.SERIES))
            .isEqualTo(variants.first())
        // An ordinary rule still asks a single call.
        assertThat(SmartListCatalogRules.discoverVariants(SmartListConditions(), MediaKind.MOVIE))
            .hasSize(1)
    }

    @Test
    fun `a rule a fetched row can satisfy still fetches`() {
        // A fetched row has no library row, so «ليست في مكتبتي» accepts it: blocking the fetch
        // would show a subset of the list's own results (the whole discover catalogue qualifies).
        assertThat(
            SmartListCatalogRules.supports(
                SmartListDefinition(
                    scope = SmartListScope.MOVIES,
                    conditions = SmartListConditions(inLibrary = false),
                ),
            ),
        ).isTrue()

        // «في مكتبتي» needs the row a fetch cannot produce: the local answer is the complete one.
        assertThat(
            SmartListCatalogRules.supports(
                SmartListDefinition(
                    scope = SmartListScope.MOVIES,
                    conditions = SmartListConditions(inLibrary = true),
                ),
            ),
        ).isFalse()

        // Every other personal rule needs a fact a fetched row never carries.
        listOf(
            SmartListConditions(minMyRating = 8.0),
            SmartListConditions(maxMyRating = 4.0),
            SmartListConditions(reviewed = true),
            SmartListConditions(watchedWithinDays = 30),
            SmartListConditions(addedWithinDays = 30),
            SmartListConditions(ratedWithinDays = 30),
            SmartListConditions(memberOfListId = 4),
            SmartListConditions(inWatchlist = true),
        ).forEach { conditions ->
            assertThat(
                SmartListCatalogRules.supports(
                    SmartListDefinition(scope = SmartListScope.MOVIES, conditions = conditions),
                ),
            ).isFalse()
        }
    }

    @Test
    fun `negative shelf rules are fetchable because a catalog row has no shelf record`() {
        // A fetched row is outside the library, not on the watchlist, not liked, has no review and
        // no score of mine: those negative rules accept it instead of blocking the fetch.
        val fetchable = SmartListConditions(
            watchState = SmartListWatchState.UNWATCHED,
            inWatchlist = false,
            liked = false,
            reviewed = false,
            inLibrary = false,
            unratedOnly = true,
        )
        assertThat(
            SmartListCatalogRules.supports(
                SmartListDefinition(scope = SmartListScope.WORKS, conditions = fetchable),
            ),
        ).isTrue()

        // The positive counterparts need a local record and stay local-only.
        listOf(
            SmartListConditions(watchState = SmartListWatchState.WATCHED),
            SmartListConditions(watchState = SmartListWatchState.IN_PROGRESS),
            SmartListConditions(inWatchlist = true),
            SmartListConditions(liked = true),
            SmartListConditions(reviewed = true),
        ).forEach { conditions ->
            assertThat(
                SmartListCatalogRules.supports(
                    SmartListDefinition(scope = SmartListScope.WORKS, conditions = conditions),
                ),
            ).isFalse()
        }
    }
}
