package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A smart list's rows must agree with the count the hub tile shows. */
class CustomListDetailUiStateTest {

    @Test
    fun `a stale type filter cannot hide rows of a smart list`() {
        val movie = libraryItem(1, position = 0, mediaType = "movie")
        val episode = libraryItem(2, position = 1, mediaType = "tv")
        val state = CustomListDetailUiState(
            list = customList(id = 1L).copy(
                kind = CustomListKind.Smart(SmartListDefinition.ALL),
                sortMode = ListSortMode.RATING,
                typeFilter = ListTypeFilter.MOVIE,
            ),
            items = listOf(movie, episode),
        )

        assertThat(state.visibleItems).containsExactly(movie, episode).inOrder()
    }

    @Test
    fun `a plain list still honours its saved filter and order`() {
        val movie = libraryItem(1, position = 0, mediaType = "movie")
        val series = libraryItem(2, position = 1, mediaType = "tv")
        val state = CustomListDetailUiState(
            list = customList(id = 1L).copy(typeFilter = ListTypeFilter.MOVIE),
            items = listOf(movie, series),
        )

        assertThat(state.visibleItems).containsExactly(movie)
    }
}
