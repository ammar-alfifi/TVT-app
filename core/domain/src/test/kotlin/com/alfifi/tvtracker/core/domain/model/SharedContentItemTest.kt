package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedContentItemTest {

    @Test
    fun `a rated work becomes the lists card entry with the owner's rating`() {
        val item = SharedContentItem(
            key = "movie:603",
            title = "المصفوفة",
            posterPath = "/f89.jpg",
            year = 1999,
            rating = 8.0,
        )

        val entry = item.toLibraryEntry()

        assertThat(entry.mediaId).isEqualTo(603L)
        assertThat(entry.mediaType).isEqualTo("movie")
        assertThat(entry.title).isEqualTo("المصفوفة")
        assertThat(entry.posterPath).isEqualTo("/f89.jpg")
        assertThat(entry.userRating).isEqualTo(8.0)
        assertThat(entry.isLiked).isFalse()
        assertThat(entry.isInWatchlist).isFalse()
    }

    @Test
    fun `a season item enters the lists card as its series`() {
        val entry = SharedContentItem(key = "tv:1396:s2:e4", rating = 9.0).toLibraryEntry()

        assertThat(entry.mediaId).isEqualTo(1396L)
        assertThat(entry.mediaType).isEqualTo("tv")
        assertThat(entry.title).isEmpty()
        assertThat(entry.userRating).isEqualTo(9.0)
    }

    @Test
    fun `a person item borrows the lists card shape with the person id`() {
        val entry = SharedContentItem(
            key = "person:31",
            title = "توم هانكس",
            posterPath = "/tom.jpg",
        ).toLibraryEntry()

        assertThat(entry.mediaId).isEqualTo(31L)
        assertThat(entry.mediaType).isEqualTo("person")
        assertThat(entry.title).isEqualTo("توم هانكس")
        assertThat(entry.userRating).isNull()
    }
}
