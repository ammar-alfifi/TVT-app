package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.feature.library.data.pinnedViewMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Upgrading from the old pinned-only modes must not reset a view the user chose. */
class PinnedViewModeTest {

    @Test
    fun `old grid and cards both mean cards`() {
        assertThat(pinnedViewMode("GRID")).isEqualTo(ListViewMode.CARDS)
        assertThat(pinnedViewMode("cards")).isEqualTo(ListViewMode.CARDS)
    }

    @Test
    fun `old rows, list and missing values mean rows`() {
        assertThat(pinnedViewMode("ROWS")).isEqualTo(ListViewMode.LIST)
        assertThat(pinnedViewMode("list")).isEqualTo(ListViewMode.LIST)
        assertThat(pinnedViewMode(null)).isEqualTo(ListViewMode.LIST)
    }
}
