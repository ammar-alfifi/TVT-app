package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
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
    fun `a plain list orders by public rating first and missing scores last`() {
        val low = libraryItem(1, position = 0).copy(meta = ListMeta(rating = 7.0))
        val missing = libraryItem(2, position = 1)
        val high = libraryItem(3, position = 2).copy(meta = ListMeta(rating = 9.0))
        val state = CustomListDetailUiState(
            list = customList(id = 1L).copy(sortMode = ListSortMode.PUBLIC_RATING),
            items = listOf(low, missing, high),
        )

        assertThat(state.visibleItems).containsExactly(high, low, missing).inOrder()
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

    @Test
    fun `a paginated episode list counts its total, not the window on screen`() {
        val window = (1..3).map { number ->
            libraryItem(number.toLong(), position = number).copy(
                itemKey = "tv:9:s1:e$number",
                itemType = ListItemType.EPISODE,
            )
        }
        val state = CustomListDetailUiState(
            list = customList(id = 1L, itemCount = 450).copy(
                kind = CustomListKind.Smart(SmartListDefinition(scope = SmartListScope.EPISODES)),
            ),
            items = window,
            totalCount = 450,
        )

        // (14) of the plan: «450 عنصراً · 450 حلقة», never «· 3 حلقة».
        assertThat(state.episodeCount).isEqualTo(450)
        assertThat(state.seasonCount).isEqualTo(0)
    }

    @Test
    fun `a mixed window never claims its own count as the total`() {
        val items = listOf(
            libraryItem(1, position = 0),
            libraryItem(2, position = 1).copy(
                itemKey = "tv:9:s1:e2",
                itemType = ListItemType.EPISODE,
            ),
        )
        val state = CustomListDetailUiState(items = items, totalCount = 12)

        // Only one row is an episode, so the total says nothing about how many episodes there are.
        assertThat(state.episodeCount).isEqualTo(1)
    }
}
