package com.alfifi.tvtracker.feature.profile.ui

import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.feature.profile.PublicProfileSection
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PublicProfileSectionFinderTest {

    private val sections = listOf(
        PublicProfileSection.Titles(
            key = "liked",
            headingRes = 0,
            items = listOf(SharedContentItem(key = "movie:603")),
        ),
        PublicProfileSection.Lists(
            lists = listOf(SharedCloudList(name = "قائمتي", itemCount = 1)),
        ),
    )

    @Test
    fun `a titles shelf is found by its key`() {
        val found = findPublicSection(sections, "liked")

        assertThat(found).isEqualTo(sections.first())
    }

    @Test
    fun `the lists shelf answers to its stat key`() {
        assertThat(findPublicSection(sections, "lists")).isEqualTo(sections[1])
    }

    @Test
    fun `the hidden-lists line answers to the lists key`() {
        val hidden = listOf(PublicProfileSection.ListsHidden)

        assertThat(findPublicSection(hidden, "lists")).isEqualTo(PublicProfileSection.ListsHidden)
    }

    @Test
    fun `a shelf this profile does not have is absent`() {
        assertThat(findPublicSection(sections, "watchlist")).isNull()
    }
}
