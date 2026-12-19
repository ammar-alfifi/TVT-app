package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The library rows build the same payload shape the shared rating dialog renders. */
class RatingSharesTest {

    @Test
    fun `a rated film becomes a work payload without external links`() {
        val entry = LibraryEntry(
            mediaId = 10,
            mediaType = "movie",
            title = "Film",
            posterPath = null,
            backdropPath = null,
            userRating = 8.5,
            review = "Good",
            isLiked = false,
            isInWatchlist = false,
            isWatched = false,
            watchedAt = null,
            updatedAt = 1L,
            imdbRating = 7.4,
        )

        val share = entry.toRatingShare()

        assertThat(share).isEqualTo(
            RatingShare.Work(
                title = "Film",
                isSeries = false,
                myRating = 8.5,
                imdbRating = 7.4,
                review = "Good",
            ),
        )
    }

    @Test
    fun `an unrated review-only row still shares and an empty row does not`() {
        val item = listItem(
            itemKey = "tv:20:s1:e3",
            title = "Episode Name",
            workTitle = "Show",
            rating = null,
            review = "Great scene",
        )
        assertThat(item.toRatingShare()).isEqualTo(
            RatingShare.Episode(
                showTitle = "Show",
                season = 1,
                episode = 3,
                episodeTitle = "Episode Name",
                myRating = null,
                review = "Great scene",
            ),
        )
        assertThat(item.copy(review = null).toRatingShare()).isNull()
    }

    @Test
    fun `an episode row uses the localized fallback show and keeps the show link`() {
        val episode = RatedEpisode(
            episodeId = 1,
            showId = 30,
            mediaType = "tv",
            showTitle = "",
            posterPath = null,
            backdropPath = null,
            season = 2,
            episode = 4,
            episodeTitle = "Title",
            stillPath = null,
            rating = 9.0,
        )

        assertThat(episode.toRatingShare("Series")).isEqualTo(
            RatingShare.Episode(
                showTitle = "Series",
                season = 2,
                episode = 4,
                episodeTitle = "Title",
                myRating = 9.0,
                review = null,
            ),
        )
    }

    private fun listItem(
        itemKey: String,
        title: String,
        workTitle: String?,
        rating: Double?,
        review: String?,
    ) = ListItem(
        itemKey = itemKey,
        itemType = ListItemType.EPISODE,
        title = title,
        subtitle = null,
        workTitle = workTitle,
        imagePath = null,
        imageKind = ListImageKind.POSTER,
        personalRating = rating,
        customImagePath = null,
        position = 0,
        review = review,
        meta = ListMeta(year = 2020, rating = 8.0),
    )
}
