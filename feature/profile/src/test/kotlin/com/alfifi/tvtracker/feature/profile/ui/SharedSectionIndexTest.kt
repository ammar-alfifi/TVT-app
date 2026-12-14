package com.alfifi.tvtracker.feature.profile.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedSectionIndexTest {

    private val sections = listOf(
        SharedSection(key = "profile", label = "الملف", firstItemIndex = 0),
        SharedSection(key = "liked", label = "أعجبني", firstItemIndex = 1),
        SharedSection(key = "rated", label = "التقييمات", firstItemIndex = 14),
        SharedSection(key = "lists", label = "القوائم", firstItemIndex = 30),
    )

    @Test
    fun `the rail follows the section whose heading has reached the top`() {
        assertThat(sharedSectionIndexFor(firstVisibleItem = 0, sections = sections)).isEqualTo(0)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 1, sections = sections)).isEqualTo(1)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 13, sections = sections)).isEqualTo(1)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 14, sections = sections)).isEqualTo(2)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 29, sections = sections)).isEqualTo(2)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 30, sections = sections)).isEqualTo(3)
        assertThat(sharedSectionIndexFor(firstVisibleItem = 500, sections = sections)).isEqualTo(3)
    }

    @Test
    fun `a single section is its own selection`() {
        val only = listOf(SharedSection(key = "profile", label = "الملف", firstItemIndex = 0))

        assertThat(sharedSectionIndexFor(firstVisibleItem = 7, sections = only)).isEqualTo(0)
    }
}
