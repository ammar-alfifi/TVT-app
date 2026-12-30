package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The activity rail and screen derive one de-duplicated, newest-first feed from the library. */
class ActivityFeedTest {

    private fun work(
        mediaId: Long,
        mediaType: String = "movie",
        rating: Double? = null,
        review: String? = null,
        liked: Boolean = false,
        ratedAt: Long? = null,
        watchedAt: Long? = null,
        updatedAt: Long = 0L,
        genreIds: List<Int> = emptyList(),
        originCountries: List<String> = emptyList(),
        originalLanguage: String? = null,
    ) = LibraryEntry(
        mediaId = mediaId,
        mediaType = mediaType,
        title = "Work $mediaId",
        posterPath = null,
        backdropPath = null,
        userRating = rating,
        review = review,
        isLiked = liked,
        isInWatchlist = false,
        isWatched = watchedAt != null,
        watchedAt = watchedAt,
        updatedAt = updatedAt,
        ratedAt = ratedAt,
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    )

    private fun episode(
        showId: Long,
        season: Int = 1,
        episode: Int = 1,
        rating: Double? = null,
        review: String? = null,
        liked: Boolean = false,
        ratedAt: Long? = null,
        watchedAt: Long? = null,
    ) = RatedEpisode(
        episodeId = showId * 100 + season * 10 + episode,
        showId = showId,
        mediaType = "tv",
        showTitle = "Show $showId",
        posterPath = null,
        backdropPath = null,
        season = season,
        episode = episode,
        episodeTitle = "Episode $season-$episode",
        stillPath = null,
        rating = rating,
        isLiked = liked,
        review = review,
        ratedAt = ratedAt,
        watchedAt = watchedAt,
    )

    @Test
    fun `all merges works and episodes newest first without repeating a reviewed work`() {
        val both = work(
            mediaId = 1,
            rating = 8.0,
            review = "great",
            ratedAt = 100L,
            updatedAt = 90L,
        )
        val reviewOnly = work(mediaId = 2, review = "only words", watchedAt = 300L, updatedAt = 900L)
        val ratedEpisode = episode(showId = 3, rating = 7.0, ratedAt = 200L, watchedAt = 150L)
        val reviewedEpisode = episode(showId = 4, review = "episode review", ratedAt = 250L)
        val sections = ProfileSections(
            loaded = true,
            ratings = listOf(both),
            ratedEpisodes = listOf(ratedEpisode, reviewedEpisode),
            reviews = listOf(both, reviewOnly),
            reviewEpisodes = listOf(reviewedEpisode),
        )

        val feed = sections.toActivityFeed()

        assertThat(feed.all.map { it.key }).containsExactly(
            "movie:2",
            "episode:tv:4:s1:e1",
            "episode:tv:3:s1:e1",
            "movie:1",
        ).inOrder()
        assertThat(feed.all).hasSize(4)
        val mergedWork = feed.all.first { it.key == "movie:1" }
        assertThat(mergedWork.rating).isEqualTo(8.0)
        assertThat(mergedWork.hasReview).isTrue()
        assertThat(mergedWork.review).isEqualTo("great")
        assertThat(feed.all.first { it.key == "movie:2" }.rating).isNull()
        assertThat(feed.all.first { it.key == "episode:tv:4:s1:e1" }.hasReview).isTrue()
    }

    @Test
    fun `counts keep each filter to its own meaning`() {
        val ratedFilm = work(mediaId = 1, rating = 8.0, ratedAt = 100L)
        val ratedSeries = work(mediaId = 2, mediaType = "tv", rating = 9.0, ratedAt = 110L)
        val reviewOnlyFilm = work(mediaId = 3, review = "words", watchedAt = 120L, updatedAt = 900L)
        val episodeRating = episode(showId = 4, rating = 7.0, ratedAt = 130L)
        val episodeReview = episode(showId = 5, review = "episode words", ratedAt = 140L)
        val sections = ProfileSections(
            loaded = true,
            ratings = listOf(ratedFilm, ratedSeries),
            ratedEpisodes = listOf(episodeRating, episodeReview),
            reviews = listOf(reviewOnlyFilm),
            reviewEpisodes = listOf(episodeReview),
        )

        val feed = sections.toActivityFeed()

        assertThat(feed.count(ActivityFilter.ALL)).isEqualTo(5)
        assertThat(feed.entries(ActivityFilter.FILMS).map { it.key }).containsExactly("movie:1")
        assertThat(feed.entries(ActivityFilter.SERIES).map { it.key }).containsExactly("tv:2")
        assertThat(feed.entries(ActivityFilter.EPISODES).map { it.key }).containsExactly(
            "episode:tv:5:s1:e1",
            "episode:tv:4:s1:e1",
        ).inOrder()
        assertThat(feed.entries(ActivityFilter.REVIEWS).map { it.key }).containsExactly(
            "episode:tv:5:s1:e1",
            "movie:3",
        ).inOrder()
    }

    @Test
    fun `anime is its own activity category and anime films stay films`() {
        val film = work(mediaId = 1, rating = 8.0, ratedAt = 100L)
        val series = work(mediaId = 2, mediaType = "tv", rating = 8.0, ratedAt = 110L)
        val animeSeries = work(
            mediaId = 3,
            mediaType = "tv",
            rating = 9.0,
            ratedAt = 120L,
            genreIds = listOf(16),
            originCountries = listOf("JP"),
            originalLanguage = "ja",
        )
        val animeFilm = work(
            mediaId = 4,
            mediaType = "movie",
            rating = 7.0,
            ratedAt = 130L,
            genreIds = listOf(16),
            originCountries = listOf("JP"),
            originalLanguage = "ja",
        )
        val feed = ProfileSections(
            loaded = true,
            ratings = listOf(film, series, animeSeries, animeFilm),
        ).toActivityFeed()

        assertThat(feed.entries(ActivityFilter.FILMS).map { it.key })
            .containsExactly("movie:4", "movie:1").inOrder()
        assertThat(feed.entries(ActivityFilter.SERIES).map { it.key })
            .containsExactly("tv:2")
        assertThat(feed.entries(ActivityFilter.ANIME).map { it.key })
            .containsExactly("tv:3")
    }

    @Test
    fun `dates fall back to the watch date and the last touch never becomes an activity date`() {
        val series = work(
            mediaId = 1,
            mediaType = "tv",
            rating = 8.0,
            ratedAt = null,
            watchedAt = 400L,
            updatedAt = 900L,
        )
        val episode = episode(showId = 2, rating = 7.0, ratedAt = null, watchedAt = 300L)
        val legacy = work(mediaId = 3, rating = 6.0, ratedAt = null, updatedAt = 800L)
        val sections = ProfileSections(
            loaded = true,
            ratings = listOf(series, legacy),
            ratedEpisodes = listOf(episode),
        )

        val feed = sections.toActivityFeed()

        assertThat(feed.series.single().date).isEqualTo(400L)
        assertThat(feed.episodes.single().date).isEqualTo(300L)
        assertThat(feed.all.last().date).isNull()
        assertThat(feed.all.map { it.key }).containsExactly(
            "tv:1",
            "episode:tv:2:s1:e1",
            "movie:3",
        ).inOrder()
    }
}
