package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** An episode row of a smart list must stay an episode all the way to the screen. */
class SmartListItemMappingTest {

    @Test
    fun `an episode keeps its own identity, still and series title`() {
        val item = row(
            mediaType = "episode",
            season = 2,
            episode = 5,
            showTitle = "مسلسل أ",
            posterPath = "/still.jpg",
            imdbRating = 8.5,
        ).toListItem(3)

        assertThat(parseListItemKey(item.itemKey))
            .isEqualTo(ListItemRef.Episode(100L, 2, 5))
        assertThat(item.itemType).isEqualTo(ListItemType.EPISODE)
        assertThat(item.workTitle).isEqualTo("مسلسل أ")
        assertThat(item.imageKind).isEqualTo(ListImageKind.STILL)
        assertThat(item.imagePath).isEqualTo("/still.jpg")
        // The show's score is not an episode score; never paint it on an episode's chip.
        assertThat(item.meta?.rating).isNull()
        assertThat(item.position).isEqualTo(3)
    }

    @Test
    fun `a work row is unchanged by the episode support`() {
        val item = row(
            mediaType = "tv",
            posterPath = "/poster.jpg",
            backdropPath = "/backdrop.jpg",
            imdbRating = 8.5,
        ).toListItem(1)

        assertThat(item.itemKey).isEqualTo("tv:100")
        assertThat(item.itemType).isEqualTo(ListItemType.TV)
        assertThat(item.imageKind).isEqualTo(ListImageKind.POSTER)
        assertThat(item.meta?.rating).isEqualTo(8.5)
        assertThat(item.meta?.stillPath).isEqualTo("/backdrop.jpg")
        assertThat(parseListItemKey(item.itemKey)).isEqualTo(ListItemRef.Series(100L))
    }

    private fun row(
        mediaType: String,
        season: Int? = null,
        episode: Int? = null,
        showTitle: String? = null,
        posterPath: String? = null,
        backdropPath: String? = null,
        imdbRating: Double? = null,
    ) = SmartListItemRow(
        mediaType = mediaType,
        mediaId = 100L,
        title = "عنوان",
        posterPath = posterPath,
        backdropPath = backdropPath,
        releaseDate = "2020-01-01",
        imdbRating = imdbRating,
        userRating = null,
        isWatched = false,
        isInWatchlist = false,
        isLiked = false,
        season = season,
        episode = episode,
        showTitle = showTitle,
    )
}
