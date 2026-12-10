package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BrowseFiltersTest {

    @Test
    fun `label is stable for equivalent queries`() {
        val first = BrowseFilters(
            kind = MediaKind.MOVIE,
            includedGenres = setOf(35, 28),
            providerIds = setOf(8, 337),
        )
        val second = BrowseFilters(
            kind = MediaKind.MOVIE,
            includedGenres = setOf(28, 35),
            providerIds = setOf(337, 8),
        )

        assertThat(first.label).isEqualTo(second.label)
    }

    @Test
    fun `label changes when the query changes`() {
        val base = BrowseFilters()

        assertThat(base.label).isNotEqualTo(base.copy(kind = MediaKind.SERIES).label)
        assertThat(base.label).isNotEqualTo(base.copy(year = 2024).label)
        assertThat(base.label).isNotEqualTo(base.copy(mode = BrowseMode.TRENDING).label)
    }

    @Test
    fun `no genre is excluded by default - only anime is isolated, via the animeOnly scope`() {
        // ANIME_SUPPORT D2: the old default `excludedGenres = {16}` is deleted. Non-Japanese
        // animation now passes every default feed; anime alone is filtered by the predicate.
        assertThat(BrowseFilters().excludedGenres).isEmpty()
        assertThat(BrowseFilters().animeOnly).isFalse()
        assertThat(BrowseFilters().label)
            .isNotEqualTo(BrowseFilters(animeOnly = true).label)
        assertThat(BrowseFilters().label)
            .isNotEqualTo(BrowseFilters(includeDonghuaInAnime = true).label)
        assertThat(BrowseFilters().label)
            .isNotEqualTo(BrowseFilters(animeOnly = true, animeCountry = "JP").label)
        assertThat(BrowseFilters(animeOnly = true).hasActiveFilters).isTrue()
        // The country is ignored outside the anime scope (documented on the field): it is
        // not an active filter there and must not change the cache label either.
        assertThat(BrowseFilters(animeCountry = "JP").hasActiveFilters).isFalse()
        assertThat(BrowseFilters(animeCountry = "JP").label).isEqualTo(BrowseFilters().label)
    }

    @Test
    fun `a manually stored full animation exclusion is still honoured as a genre filter`() {
        val legacy = BrowseFilters(excludedGenres = setOf(BrowseFilters.ANIMATION_GENRE_ID))

        assertThat(legacy.excludedGenres).containsExactly(BrowseFilters.ANIMATION_GENRE_ID)
        assertThat(legacy.hasActiveFilters).isTrue()
    }

    @Test
    fun `hasActiveFilters reflects non-default values`() {
        assertThat(BrowseFilters().hasActiveFilters).isFalse()
        assertThat(BrowseFilters(year = 2020).hasActiveFilters).isTrue()
        assertThat(BrowseFilters(sort = SortOption.RATING).hasActiveFilters).isTrue()
    }

    @Test
    fun `popularity and rating labels stay distinct despite the shared fetch order`() {
        val popularity = BrowseFilters(sort = SortOption.POPULARITY)
        val rating = BrowseFilters(sort = SortOption.RATING)

        assertThat(popularity.sort.apiValue).isEqualTo(rating.sort.apiValue)
        assertThat(popularity.label).isNotEqualTo(rating.label)
    }

    @Test
    fun `minimum imdb votes is part of the query identity`() {
        assertThat(BrowseFilters().label).isNotEqualTo(BrowseFilters(minImdbVotes = 500).label)
        assertThat(BrowseFilters(minImdbVotes = 500).hasActiveFilters).isTrue()
    }

    @Test
    fun `popularity is the default sort`() {
        assertThat(BrowseFilters().sort).isEqualTo(SortOption.POPULARITY)
    }

    @Test
    fun `only the ranking-sorted queries consult the global ranking`() {
        assertThat(SortOption.POPULARITY.rankBy).isEqualTo(RankBy.VOTES)
        assertThat(SortOption.RATING.rankBy).isEqualTo(RankBy.RATING)
        assertThat(SortOption.NEWEST.rankBy).isNull()
        assertThat(SortOption.OLDEST.rankBy).isNull()
    }
}
