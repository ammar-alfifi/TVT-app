package com.alfifi.tvtracker.core.domain.recommendation

import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class RecommendationRankerTest {

    @Test
    fun `an empty library falls back to trending without claiming personalization`() {
        val feed = RecommendationRanker.rank(
            signals = emptyList(),
            candidates = listOf(candidate(1, RecommendationSource.TRENDING, imdbRating = 8.1)),
            limit = 5,
            nowMillis = NOW,
        )

        assertThat(feed.personalized).isFalse()
        assertThat(feed.items.single().reason).isEqualTo(RecommendationReason.Trending)
    }

    @Test
    fun `liked and highly rated genres outrank a generic candidate`() {
        val signals = listOf(
            signal(10, genres = listOf(28), liked = true, rating = 9.0),
            signal(11, genres = listOf(28), rating = 8.5),
            signal(12, genres = listOf(35), rating = 3.0),
        )
        val candidates = listOf(
            candidate(100, RecommendationSource.GENRE, genres = listOf(28), imdbRating = 7.8),
            candidate(101, RecommendationSource.TRENDING, genres = listOf(18), imdbRating = 8.4),
            candidate(102, RecommendationSource.GENRE, genres = listOf(35), imdbRating = 8.4),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 3, nowMillis = NOW)

        assertThat(feed.personalized).isTrue()
        assertThat(feed.items.map { it.media.mediaId }).containsExactly(100L, 101L, 102L).inOrder()
        assertThat(feed.items.first().reason).isEqualTo(RecommendationReason.FavoriteGenre(28))
    }

    @Test
    fun `every tracked title is excluded even when a provider recommends it`() {
        val signals = listOf(
            signal(10, genres = listOf(28), liked = true),
            signal(11, genres = listOf(28), inWatchlist = true),
            signal(12, genres = listOf(28), rating = 8.0),
        )

        val feed = RecommendationRanker.rank(
            signals = signals,
            candidates = listOf(
                candidate(10, RecommendationSource.ANCHOR, anchorTitle = "محفوظ"),
                candidate(11, RecommendationSource.GENRE),
                candidate(12, RecommendationSource.TRENDING),
                candidate(13, RecommendationSource.TRENDING),
            ),
            limit = 10,
            nowMillis = NOW,
        )

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(13L)
    }

    @Test
    fun `adult and anime candidates never reach the default feed, western animation does`() {
        // ANIME_SUPPORT D2: the blanket genre-16 exclusion is gone. Japanese animation is
        // isolated by the one predicate; a US cartoon (16, US/en) ranks like everything else.
        val feed = RecommendationRanker.rank(
            signals = listOf(signal(10, genres = listOf(28), liked = true)),
            candidates = listOf(
                candidate(1, RecommendationSource.TRENDING, adult = true),
                candidate(
                    2,
                    RecommendationSource.TRENDING,
                    genres = listOf(16),
                    countries = listOf("JP"),
                    language = "ja",
                    mediaType = "tv",
                ),
                candidate(
                    4,
                    RecommendationSource.TRENDING,
                    genres = listOf(16),
                    countries = listOf("US"),
                    language = "en",
                ),
                candidate(3, RecommendationSource.TRENDING, genres = listOf(28)),
            ),
            limit = 10,
            nowMillis = NOW,
        )

        assertThat(feed.items.map { it.media.mediaId }).contains(3L)
        assertThat(feed.items.map { it.media.mediaId }).contains(4L)
        assertThat(feed.items.map { it.media.mediaId }).doesNotContain(1L)
        assertThat(feed.items.map { it.media.mediaId }).doesNotContain(2L)
    }

    @Test
    fun `a japanese animation film is ordinary animation and stays in the movie feed`() {
        val animeFilm = candidate(
            6,
            RecommendationSource.TRENDING,
            genres = listOf(16),
            countries = listOf("JP"),
            language = "ja",
            mediaType = "movie",
        )

        val feed = RecommendationRanker.rank(
            signals = listOf(signal(10, genres = listOf(28), liked = true)),
            candidates = listOf(animeFilm),
            limit = 10,
            nowMillis = NOW,
        )

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(6L)
    }

    @Test
    fun `the anime tab lifts the isolation for Japanese anime only`() {
        val anime = candidate(
            2,
            RecommendationSource.TRENDING,
            genres = listOf(16),
            countries = listOf("JP"),
            language = "ja",
            mediaType = "tv",
        )
        val chinese = candidate(
            5,
            RecommendationSource.TRENDING,
            genres = listOf(16),
            countries = listOf("CN"),
            language = "zh",
            mediaType = "tv",
        )
        val signals = listOf(signal(10, genres = listOf(16), liked = true))

        val tabFeed = RecommendationRanker.rank(
            signals,
            listOf(anime, chinese),
            limit = 10,
            nowMillis = NOW,
            includeAnime = true,
        )
        // Non-Japanese animation stays out even inside the tab.
        assertThat(tabFeed.items.map { it.media.mediaId }).containsExactly(2L)
        assertThat(tabFeed.items.map { it.media.mediaId }).doesNotContain(5L)
    }

    @Test
    fun `a duplicate keeps the strongest source and its explanation`() {
        val candidates = listOf(
            candidate(7, RecommendationSource.TRENDING, sourceRank = 0),
            candidate(7, RecommendationSource.GENRE, sourceRank = 8),
            candidate(7, RecommendationSource.ANCHOR, sourceRank = 5, anchorTitle = "عمل أحببته", anchorLiked = true),
        )

        val feed = RecommendationRanker.rank(
            signals = listOf(signal(10, liked = true)),
            candidates = candidates,
            limit = 10,
            nowMillis = NOW,
        )

        assertThat(feed.items).hasSize(1)
        assertThat(feed.items.single().reason)
            .isEqualTo(RecommendationReason.SimilarTo("عمل أحببته", liked = true))
    }

    @Test
    fun `the result penalizes repetition instead of filling every slot with one genre`() {
        val signals = (1..4).map { signal(it.toLong(), genres = listOf(28), liked = true) }
        val candidates = listOf(
            candidate(100, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 9.5),
            candidate(101, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 9.4),
            candidate(102, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 9.3),
            candidate(103, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 9.2),
            candidate(104, RecommendationSource.TRENDING, genres = listOf(18), imdbRating = 8.0),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 3, nowMillis = NOW)

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(100L, 104L, 101L).inOrder()
    }

    @Test
    fun `a low rating teaches a negative preference`() {
        val signals = listOf(signal(10, genres = listOf(27), rating = 2.0, watched = true))
        val candidates = listOf(
            candidate(100, RecommendationSource.GENRE, genres = listOf(27), imdbRating = 8.8),
            candidate(101, RecommendationSource.GENRE, genres = listOf(18), imdbRating = 8.0),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 2, nowMillis = NOW)

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(101L, 100L).inOrder()
    }

    @Test
    fun `anchors prefer strong recent taste in the requested kind`() {
        val signals = listOf(
            signal(1, mediaType = "tv", genres = listOf(18), rating = 9.0, updatedAt = NOW - 30 * DAY),
            signal(2, mediaType = "movie", genres = listOf(28), liked = true, updatedAt = NOW),
            signal(3, mediaType = "tv", genres = listOf(28), liked = true, rating = 8.0, updatedAt = NOW - DAY),
            signal(4, mediaType = "tv", genres = listOf(35), rating = 4.0, updatedAt = NOW),
        )

        val anchors = RecommendationRanker.anchors(signals, MediaKind.SERIES, limit = 2, nowMillis = NOW)

        assertThat(anchors.map { it.mediaId }).containsExactly(3L, 1L).inOrder()
    }

    @Test
    fun `favorite genres ignore neutral and disliked signals`() {
        val signals = listOf(
            signal(1, genres = listOf(28, 12), liked = true),
            signal(2, genres = listOf(28), rating = 8.0),
            signal(3, genres = listOf(35), rating = 3.0),
            signal(4, genres = listOf(18), inWatchlist = true),
        )

        assertThat(RecommendationRanker.favoriteGenres(signals, limit = 3, nowMillis = NOW))
            .containsExactly(28, 12, 18).inOrder()
    }

    @Test
    fun `unknown metadata still produces a usable recommendation`() {
        val feed = RecommendationRanker.rank(
            signals = listOf(signal(10, liked = true)),
            candidates = listOf(
                candidate(
                    100,
                    RecommendationSource.ANCHOR,
                    genres = emptyList(),
                    releaseDate = null,
                    runtimeMinutes = null,
                    imdbRating = null,
                    anchorTitle = "عمل",
                ),
            ),
            limit = 1,
            nowMillis = NOW,
        )

        assertThat(feed.items.single().media.mediaId).isEqualTo(100L)
        assertThat(feed.items.single().score.isFinite()).isTrue()
    }

    @Test
    fun `a candidate near the liked runtime outranks one a full tolerance away`() {
        val signals = listOf(signal(10, liked = true, runtimeMinutes = 100))
        val far = candidate(101, RecommendationSource.GENRE, runtimeMinutes = 220, imdbRating = 8.0)
        val near = candidate(100, RecommendationSource.GENRE, runtimeMinutes = 100, imdbRating = 8.0)

        val feed = RecommendationRanker.rank(signals, listOf(far, near), limit = 2, nowMillis = NOW)

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(100L, 101L).inOrder()
    }

    @Test
    fun `signals without a runtime leave runtime unscored instead of crashing`() {
        val signals = listOf(signal(10, liked = true, runtimeMinutes = null))
        val candidates = listOf(
            candidate(100, RecommendationSource.GENRE, runtimeMinutes = 90, imdbRating = 8.0),
            candidate(101, RecommendationSource.GENRE, runtimeMinutes = 300, imdbRating = 8.0),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 2, nowMillis = NOW)

        // No preferred runtime exists, so both score the neutral runtime term and the
        // provider order decides — the first candidate stays first.
        assertThat(feed.items.map { it.media.mediaId }).containsExactly(100L, 101L).inOrder()
    }

    @Test
    fun `recent taste outweighs the same taste from a year ago`() {
        val signals = listOf(
            signal(10, genres = listOf(28), liked = true, updatedAt = NOW - 365 * DAY),
            signal(11, genres = listOf(18), liked = true, updatedAt = NOW),
        )
        val candidates = listOf(
            candidate(100, RecommendationSource.GENRE, genres = listOf(28), imdbRating = 8.0),
            candidate(101, RecommendationSource.GENRE, genres = listOf(18), imdbRating = 8.0),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 2, nowMillis = NOW)

        assertThat(feed.items.first().media.mediaId).isEqualTo(101L)
    }

    @Test
    fun `bayesian quality trusts many votes more than a tiny high score`() {
        val signals = listOf(signal(10, liked = true))
        val candidates = listOf(
            candidate(100, RecommendationSource.TRENDING, imdbRating = 7.5, imdbVotes = 40),
            candidate(101, RecommendationSource.TRENDING, imdbRating = 7.5, imdbVotes = 10_000),
        )

        val feed = RecommendationRanker.rank(signals, candidates, limit = 2, nowMillis = NOW)

        assertThat(feed.items.map { it.media.mediaId }).containsExactly(101L, 100L).inOrder()
    }

    @Test
    fun `confidence grows with the strength of decayed positive signals`() {
        val cold = RecommendationRanker.rank(
            signals = listOf(signal(10, watched = true)),
            candidates = listOf(candidate(100, RecommendationSource.TRENDING)),
            limit = 1,
            nowMillis = NOW,
        )
        val growing = RecommendationRanker.rank(
            signals = listOf(signal(10, liked = true)),
            candidates = listOf(candidate(100, RecommendationSource.TRENDING)),
            limit = 1,
            nowMillis = NOW,
        )
        val strong = RecommendationRanker.rank(
            signals = (1..4).map { signal(it.toLong(), liked = true) },
            candidates = listOf(candidate(100, RecommendationSource.TRENDING)),
            limit = 1,
            nowMillis = NOW,
        )

        assertThat(cold.confidence).isEqualTo(RecommendationConfidence.COLD)
        assertThat(cold.personalized).isFalse()
        assertThat(growing.confidence).isEqualTo(RecommendationConfidence.GROWING)
        assertThat(strong.confidence).isEqualTo(RecommendationConfidence.STRONG)
    }

    @Test
    fun `episode completion and ratings strengthen a series without double counting`() {
        val plain = signal(10, mediaType = "tv", genres = listOf(18), watched = true)
        val enriched = signal(
            11,
            mediaType = "tv",
            genres = listOf(18),
            watched = true,
            episodeCompletion = 0.8,
            episodeRating = 9.0,
        )

        assertThat(enriched.affinity).isGreaterThan(plain.affinity)
        assertThat(enriched.affinity).isLessThan(plain.affinity + 0.75)
    }

    @Test
    fun `an abandoned unfinished series receives only a small negative nudge`() {
        val active = signal(10, mediaType = "tv", watched = true, episodeCompletion = 0.2)
        val abandoned = signal(
            11,
            mediaType = "tv",
            watched = true,
            episodeCompletion = 0.2,
            abandoned = true,
        )

        assertThat(abandoned.affinity).isLessThan(active.affinity)
        assertThat(active.affinity - abandoned.affinity).isAtMost(0.3)
    }

    @Test
    fun `exploration is deterministic for a day and carries an explicit reason`() {
        val signals = (1..4).map { signal(it.toLong(), genres = listOf(28), liked = true) }
        val candidates = listOf(
            candidate(100, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 9.0),
            candidate(101, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.9),
            candidate(102, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.8),
            candidate(103, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.7),
            candidate(104, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.6),
            candidate(105, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.5),
            candidate(106, RecommendationSource.ANCHOR, genres = listOf(28), imdbRating = 8.4),
            candidate(107, RecommendationSource.TRENDING, genres = listOf(18), imdbRating = 8.0),
            candidate(108, RecommendationSource.TRENDING, genres = listOf(35), imdbRating = 8.0),
        )

        val first = RecommendationRanker.rank(signals, candidates, limit = 8, nowMillis = NOW)
        val repeated = RecommendationRanker.rank(signals, candidates, limit = 8, nowMillis = NOW)
        val tomorrow = RecommendationRanker.rank(signals, candidates, limit = 8, nowMillis = NOW + DAY)

        assertThat(first.items).hasSize(8)
        assertThat(first.items.last().reason).isEqualTo(RecommendationReason.Discovery)
        assertThat(repeated.items.map { it.media.mediaId }).isEqualTo(first.items.map { it.media.mediaId })
        assertThat(tomorrow.items.last().media.mediaId).isNotEqualTo(first.items.last().media.mediaId)
    }

    private fun signal(
        id: Long,
        mediaType: String = "movie",
        genres: List<Int> = emptyList(),
        liked: Boolean = false,
        rating: Double? = null,
        watched: Boolean = false,
        inWatchlist: Boolean = false,
        updatedAt: Long = NOW,
        episodeCompletion: Double = 0.0,
        episodeRating: Double? = null,
        abandoned: Boolean = false,
        runtimeMinutes: Int? = 100,
    ) = RecommendationSignal(
        mediaId = id,
        mediaType = mediaType,
        title = "signal-$id",
        genreIds = genres,
        releaseDate = "2020-01-01",
        runtimeMinutes = runtimeMinutes,
        isLiked = liked,
        rating = rating,
        isWatched = watched,
        inWatchlist = inWatchlist,
        updatedAt = updatedAt,
        episodeCompletion = episodeCompletion,
        episodeRating = episodeRating,
        abandoned = abandoned,
    )

    private fun candidate(
        id: Long,
        source: RecommendationSource,
        sourceRank: Int = 0,
        genres: List<Int> = emptyList(),
        releaseDate: String? = "2024-01-01",
        runtimeMinutes: Int? = 100,
        imdbRating: Double? = 8.0,
        imdbVotes: Int? = null,
        adult: Boolean = false,
        countries: List<String> = emptyList(),
        language: String? = null,
        anchorTitle: String? = null,
        anchorLiked: Boolean = false,
        mediaType: String = "movie",
    ) = RecommendationCandidate(
        media = MediaSummary(
            mediaId = id,
            mediaType = mediaType,
            title = "candidate-$id",
            originalTitle = null,
            posterPath = null,
            backdropPath = null,
            overview = null,
            releaseDate = releaseDate,
            imdbRating = imdbRating,
            imdbVotes = imdbVotes,
            isAdult = adult,
            genreIds = genres,
            runtimeMinutes = runtimeMinutes,
            originCountries = countries,
            originalLanguage = language,
        ),
        source = source,
        sourceRank = sourceRank,
        anchorTitle = anchorTitle,
        anchorLiked = anchorLiked,
    )

    private companion object {
        val NOW = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()
        const val DAY = 24L * 60 * 60 * 1000
    }
}
