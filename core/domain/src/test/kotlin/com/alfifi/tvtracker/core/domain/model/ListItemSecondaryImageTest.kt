package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Only an episode card supports the stacked second poster (the image sheet follows this gate). */
class ListItemSecondaryImageTest {

    @Test
    fun `an episode with a second picture stacks it`() {
        val episode = item(ListItemType.EPISODE, secondary = "/second.jpg")

        assertThat(episode.supportsSecondaryImage).isTrue()
        assertThat(episode.showsSecondaryPoster).isTrue()
    }

    @Test
    fun `an episode without a second picture stays single`() {
        val episode = item(ListItemType.EPISODE, secondary = null)

        assertThat(episode.supportsSecondaryImage).isTrue()
        assertThat(episode.showsSecondaryPoster).isFalse()
    }

    @Test
    fun `other kinds never stack a second picture, even when an import carries one`() {
        listOf(
            ListItemType.MOVIE,
            ListItemType.TV,
            ListItemType.SEASON,
            ListItemType.PERSON,
            ListItemType.CHARACTER,
        ).forEach { type ->
            val item = item(type, secondary = "/second.jpg")

            assertThat(item.supportsSecondaryImage).isFalse()
            assertThat(item.showsSecondaryPoster).isFalse()
        }
    }

    private fun item(type: ListItemType, secondary: String?) = ListItem(
        itemKey = keyFor(type),
        itemType = type,
        title = "Title",
        subtitle = null,
        workTitle = null,
        imagePath = "/image.jpg",
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = 0,
        secondaryImagePath = secondary,
    )

    private fun keyFor(type: ListItemType): String = when (type) {
        ListItemType.MOVIE -> "movie:1"
        ListItemType.TV -> "tv:2"
        ListItemType.SEASON -> "tv:2:s1"
        ListItemType.EPISODE -> "tv:2:s1:e3"
        ListItemType.PERSON -> "person:4"
        ListItemType.CHARACTER -> "character:4:2"
    }
}
