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
    fun `animation is excluded by default`() {
        assertThat(BrowseFilters().excludedGenres)
            .containsExactly(BrowseFilters.ANIMATION_GENRE_ID)
    }

    @Test
    fun `hasActiveFilters reflects non-default values`() {
        assertThat(BrowseFilters().hasActiveFilters).isFalse()
        assertThat(BrowseFilters(year = 2020).hasActiveFilters).isTrue()
        assertThat(BrowseFilters(sort = SortOption.RATING).hasActiveFilters).isTrue()
    }
}
