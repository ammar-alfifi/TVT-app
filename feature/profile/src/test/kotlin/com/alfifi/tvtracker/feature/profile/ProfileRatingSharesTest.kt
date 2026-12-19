package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProfileRatingSharesTest {

    @Test
    fun `rated entry carries the work link and skips an empty row`() {
        val entry = LibraryEntry(
            mediaId = 5,
            mediaType = "tv",
            title = "Show",
            posterPath = null,
            backdropPath = null,
            userRating = 9.0,
            review = null,
            isLiked = false,
            isInWatchlist = false,
            isWatched = false,
            watchedAt = null,
            updatedAt = 1L,
        )

        val share = entry.toProfileRatingShare() as RatingShare.Work
        assertThat(share.title).isEqualTo("Show")
        assertThat(entry.copy(userRating = null).toProfileRatingShare()).isNull()
    }

    @Test
    fun `rated episode uses its title and show fallback`() {
        val episode = RatedEpisode(
            episodeId = 2,
            showId = 6,
            mediaType = "tv",
            showTitle = "",
            posterPath = null,
            backdropPath = null,
            season = 1,
            episode = 2,
            episodeTitle = "Ep",
            stillPath = null,
            rating = 7.5,
        )
        val share = episode.toProfileRatingShare("Series") as RatingShare.Episode

        assertThat(share.showTitle).isEqualTo("Series")
        assertThat(share.episodeTitle).isEqualTo("Ep")
    }
}
