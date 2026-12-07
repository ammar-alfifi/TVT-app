package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The bottom bar is three tabs (Explore, Library, Profile). These tests pin that shape, because two
 * things depend on it silently: a restored tab index from an older four-tab build, and the bar's
 * mapping between position and destination.
 */
class TabIndexTest {

    @Test
    fun `the bar is three tabs and the order is fixed`() {
        assertThat(tabKey(0)).isEqualTo(Home)
        assertThat(tabKey(1)).isEqualTo(Library)
        assertThat(tabKey(TAB_PROFILE)).isEqualTo(Profile)

        assertThat(tabIndexOf(Home)).isEqualTo(0)
        assertThat(tabIndexOf(Library)).isEqualTo(1)
        assertThat(tabIndexOf(Profile)).isEqualTo(TAB_PROFILE)
        assertThat(TAB_PROFILE).isEqualTo(2)
    }

    @Test
    fun `every tab maps back to its own index`() {
        listOf(Home, Library, Profile).forEach { key ->
            val index = tabIndexOf(key)
            assertThat(index).isNotNull()
            assertThat(tabKey(requireNotNull(index))).isEqualTo(key)
        }
    }

    /** Notifications stopped being a tab when it moved into Settings; it must not claim a slot. */
    @Test
    fun `the notifications screen is not a tab`() {
        assertThat(tabIndexOf(Notifications)).isNull()
        assertThat((0..2).map(::tabKey)).doesNotContain(Notifications)
    }

    @Test
    fun `a saved index from the four-tab build lands on the last tab instead of crashing`() {
        // 3 was Profile in the four-tab bar; 2 was the notifications page. Both must survive an
        // update without an IndexOutOfBoundsException on the tab stacks.
        assertThat(safeTabIndex(3, tabCount = 3)).isEqualTo(2)
        assertThat(safeTabIndex(2, tabCount = 3)).isEqualTo(2)
        assertThat(safeTabIndex(9, tabCount = 3)).isEqualTo(2)
        assertThat(safeTabIndex(-1, tabCount = 3)).isEqualTo(0)
        assertThat(safeTabIndex(0, tabCount = 3)).isEqualTo(0)
        assertThat(safeTabIndex(1, tabCount = 3)).isEqualTo(1)
    }
}
