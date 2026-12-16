package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.feature.details.ui.shareChartRows
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

/** Pure aggregation behind the ratings sheet and the season progress card. */
@Suppress("LargeClass") // one insights surface's whole contract, helpers private to this file
class DetailsInsightsTest {

    @Test
    fun `histogram buckets episode scores into ten buckets`() {
        val ratings = mapOf(
            1 to mapOf(
                1 to rating(8.0),
                2 to rating(8.4),
                3 to rating(9.6),
            ),
            2 to mapOf(
                1 to rating(7.5),
            ),
        )

        val seasons = listOf(summary(1).copy(numbers = listOf(1, 2, 3)), summary(2))
        val histogram = DetailsInsights.ratingHistogram(seasons, ratings)

        assertThat(histogram).hasSize(10)
        assertThat(histogram[7]).isEqualTo(3) // 8.0, 8.4 and 7.5 (nearest integer)
        assertThat(histogram[9]).isEqualTo(1) // 9.6
        assertThat(histogram.sum()).isEqualTo(4)
    }

    @Test
    fun `season averages skip seasons without rated episodes`() {
        val seasons = listOf(summary(1), summary(2), summary(3))
        val ratings = mapOf(
            1 to mapOf(1 to rating(8.0), 2 to rating(9.0)),
            3 to mapOf(1 to rating(7.0)),
        )

        val points = DetailsInsights.seasonRatingAverages(seasons, ratings)

        assertThat(points.map { it.seasonNumber }).containsExactly(1, 3).inOrder()
        assertThat(points.first().average).isWithin(0.001).of(8.5)
        assertThat(points.first().episodeCount).isEqualTo(2)
    }

    @Test
    fun `user season averages skip unrated seasons and null ratings`() {
        val seasons = listOf(summary(1), summary(2), summary(3))
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = 8.0),
                2 to EpisodeWatchState(1, 2, isWatched = true, userRating = 10.0),
                // Episode 3 is outside the helper summary's spine (1, 2) and must not count.
                3 to EpisodeWatchState(1, 3, isWatched = true, userRating = 4.0),
            ),
            3 to mapOf(
                1 to EpisodeWatchState(3, 1, isWatched = true, userRating = 6.0),
            ),
        )

        val points = DetailsInsights.seasonUserRatingAverages(seasons, states)

        assertThat(points.map { it.seasonNumber }).containsExactly(1, 3).inOrder()
        assertThat(points.first().average).isWithin(0.001).of(9.0)
        assertThat(points.first().episodeCount).isEqualTo(2)
    }

    @Test
    fun `season progress counts watched episodes and remaining minutes`() {
        val episodes = listOf(
            episode(number = 1, runtime = 50),
            episode(number = 2, runtime = 45),
            episode(number = 3, runtime = null),
        )
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            ),
        )

        val progress = DetailsInsights.seasonProgress(episodes, states, seasonNumber = 1)

        assertThat(progress.watched).isEqualTo(1)
        assertThat(progress.total).isEqualTo(3)
        assertThat(progress.minutesLeft).isEqualTo(45)
        assertThat(progress.fraction).isWithin(0.001f).of(1f / 3f)
    }

    @Test
    fun `season progress counts every episode of the season`() {
        val airedEpisodes = 10
        val aired = "2001-01-01"
        val future = "2999-01-01"
        val episodes = (1..12).map { number ->
            episode(number, runtime = 45).copy(
                airDate = if (number <= airedEpisodes) aired else future,
            )
        }
        val states = mapOf(1 to (1..12).associate { it to watched(it) })

        val progress = DetailsInsights.seasonProgress(episodes, states, seasonNumber = 1)

        // The season is what its rows say it is: an announced episode that was recorded is
        // progress, and the count never shrinks to the aired part.
        assertThat(progress.watched).isEqualTo(12)
        assertThat(progress.total).isEqualTo(12)
        assertThat(progress.minutesLeft).isEqualTo(0)
        assertThat(progress.fraction).isEqualTo(1f)
    }

    @Test
    fun `a recorded announced episode counts as watched and owes nothing`() {
        // Tomorrow, captured inside this test: `seasonProgress` reads its own clock, so the
        // future date must be derived from the same run, not frozen when the class loaded.
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val episodes = listOf(
            episode(number = 1, runtime = 45).copy(airDate = "2001-01-01"),
            episode(number = 2, runtime = 60).copy(airDate = tomorrow),
        )
        val states = mapOf(1 to mapOf(2 to watched(2)))

        val progress = DetailsInsights.seasonProgress(episodes, states, seasonNumber = 1)

        // An episode dated tomorrow is a row the user recorded: it is watched, and it is not a
        // debt — the only owed minutes are the aired episode nobody marked.
        assertThat(progress.watched).isEqualTo(1)
        assertThat(progress.total).isEqualTo(2)
        assertThat(progress.minutesLeft).isEqualTo(45)
        assertThat(progress.partial).isFalse()
    }

    @Test
    fun `a season with an unwatched announced episode is not complete`() {
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val episodes = listOf(
            episode(number = 1, runtime = 45).copy(airDate = "2001-01-01"),
            episode(number = 2, runtime = 60).copy(airDate = tomorrow),
        )
        val states = mapOf(1 to mapOf(1 to watched(1)))

        val progress = DetailsInsights.seasonProgress(episodes, states, seasonNumber = 1)

        // One hole left, so the season is not finished; the announced episode owes nothing yet.
        assertThat(progress.watched).isEqualTo(1)
        assertThat(progress.total).isEqualTo(2)
        assertThat(progress.fraction).isLessThan(1f)
        assertThat(progress.minutesLeft).isEqualTo(0)
    }

    @Test
    fun `season progress leaves minutes only for the aired remainder`() {
        val airedEpisodes = 10
        val aired = "2001-01-01"
        val future = "2999-01-01"
        val episodes = (1..12).map { number ->
            val runtime = if (number in 9..10) 40 else 999
            episode(number, runtime = runtime).copy(
                airDate = if (number <= airedEpisodes) aired else future,
            )
        }
        val states = mapOf(1 to (1..8).associate { it to watched(it) })

        val progress = DetailsInsights.seasonProgress(episodes, states, seasonNumber = 1)

        // Episodes 9 and 10 are the only watchable unwatched ones; the future 11 and 12 owe
        // nothing, even though every unaired row carries a heavy runtime.
        assertThat(progress.watched).isEqualTo(8)
        assertThat(progress.total).isEqualTo(12)
        val expectedMinutes = episodes
            .filter { it.episodeNumber in 9..10 }
            .sumOf { it.runtime ?: 0 }
        assertThat(progress.minutesLeft).isEqualTo(expectedMinutes)
    }

    @Test
    fun `main cast splits at the tenth billing position`() {
        val cast = (0..11).map { index ->
            CastMember(
                personId = index.toLong(),
                name = "Person $index",
                character = null,
                profilePath = null,
                order = index,
            )
        }

        assertThat(DetailsInsights.mainCast(cast)).hasSize(10)
        assertThat(DetailsInsights.supportingCast(cast)).hasSize(2)
    }

    @Test
    fun `compact counts keep one decimal where it helps`() {
        fun count(value: Int) = DetailsInsights.formatCompactCount(value, "%1\$sM", "%1\$sK")

        assertThat(count(999)).isEqualTo("999")
        assertThat(count(5_556)).isEqualTo("5.6K")
        assertThat(count(70_000)).isEqualTo("70K")
        assertThat(count(2_692_312)).isEqualTo("2.7M")
    }

    @Test
    fun `share link follows the media type`() {
        val movie = com.alfifi.tvtracker.core.domain.model.MediaDetails(
            mediaId = 27205,
            mediaType = "movie",
            title = "Inception",
            originalTitle = null,
            tagline = null,
            overview = null,
            posterPath = null,
            backdropPath = null,
            releaseDate = null,
            runtime = null,
            status = null,
            homepage = null,
            genres = emptyList(),
            externalIds = null,
            imdbRating = null,
            numberOfSeasons = null,
            numberOfEpisodes = null,
            seasons = emptyList(),
            cast = emptyList(),
            crew = emptyList(),
            videos = emptyList(),
            images = emptyList(),
            recommendations = emptyList(),
            providers = emptyList(),
            networks = emptyList(),
            fetchedAt = 0L,
        )

        assertThat(ShareInsights.shareLink(movie))
            .isEqualTo("https://www.themoviedb.org/movie/27205")
        assertThat(ShareInsights.shareLink(movie.copy(mediaType = "tv", mediaId = 1396)))
            .isEqualTo("https://www.themoviedb.org/tv/1396")
    }

    @Test
    fun `share text carries title, verdict and link in order`() {
        val details = detailsWithSeasons(summary(1)).copy(
            title = "Chernobyl",
            originalTitle = "Chernobyl",
            genres = listOf(Genre(18, "Drama")),
            imdbRating = ImdbRating(rating = 9.3, votes = 600_000, source = "imdb"),
        )

        val text = ShareInsights.shareText(
            details = details,
            link = ShareInsights.shareLink(details),
            metaLine = "Series · 2019 · Drama",
            userRating = 9.5,
            review = "  Masterpiece.  ",
            watched = true,
            myRatingFormat = "My rating: %1\$s",
            imdbFormat = "IMDb %1\$s",
            watchedLabel = "Watched",
        )

        // The original title is the same word as the title (case-insensitively), so it is
        // not repeated; my rating precedes IMDb's, and the link closes the message.
        assertThat(text).isEqualTo(
            "Chernobyl\n" +
                "Series · 2019 · Drama\n" +
                "My rating: 9.5\n" +
                "IMDb 9.3\n" +
                "Watched\n" +
                "“Masterpiece.”\n" +
                "https://www.themoviedb.org/tv/1",
        )
    }

    @Test
    fun `share text keeps a distinct original title and skips absent verdicts`() {
        val details = detailsWithSeasons(summary(1)).copy(
            title = "الأب الروحي",
            originalTitle = "The Godfather",
            mediaType = "movie",
        )

        val text = ShareInsights.shareText(
            details = details,
            link = "https://www.themoviedb.org/movie/238",
            metaLine = "",
            userRating = null,
            review = "  ",
            watched = false,
            myRatingFormat = "My rating: %1\$s",
            imdbFormat = "IMDb %1\$s",
            watchedLabel = "Watched",
        )

        assertThat(text).isEqualTo(
            "الأب الروحي\nThe Godfather\nhttps://www.themoviedb.org/movie/238",
        )
    }

    @Test
    fun `share chart rows fall back to dense counts for unsealed seasons`() {
        // TMDB summaries arrive with numbers empty until a season is sealed; reading the
        // raw spine gave the chart zero rows (and a blank export) for such a series.
        val details = detailsWithSeasons(
            summary(1).copy(numbers = emptyList(), episodeCount = 5),
            summary(2).copy(numbers = listOf(1, 2), episodeCount = 2),
        )
        val points = listOf(
            SeasonRatingPoint(seasonNumber = 1, average = 9.0, episodeCount = 5),
            SeasonRatingPoint(seasonNumber = 2, average = 8.0, episodeCount = 2),
        )

        assertThat(shareChartRows(details, points)).isEqualTo(5)
    }

    @Test
    fun `share file name slugifies the title and falls back when it is punctuation`() {
        val details = detailsWithSeasons(summary(1))

        assertThat(ShareInsights.shareFileName(details.copy(title = "The Godfather")))
            .isEqualTo("The-Godfather-card.png")
        assertThat(ShareInsights.shareFileName(details.copy(title = "الأب   الروحي!")))
            .isEqualTo("الأب-الروحي-card.png")
        assertThat(ShareInsights.shareFileName(details.copy(title = "العرّاب")))
            .isEqualTo("العرّاب-card.png")
        assertThat(ShareInsights.shareFileName(details.copy(title = "!!!")))
            .isEqualTo("media-card.png")
        assertThat(ShareInsights.shareFileName(details.copy(title = "a".repeat(60))))
            .isEqualTo("${"a".repeat(40)}-card.png")
    }

    @Test
    fun `share text carries the liked verdict and the watch progress after watched`() {
        val details = detailsWithSeasons(summary(1)).copy(imdbRating = ImdbRating(9.3, 600_000, "imdb"))

        val text = ShareInsights.shareText(
            details = details,
            link = "https://www.themoviedb.org/tv/1",
            metaLine = "Series",
            userRating = null,
            review = null,
            watched = true,
            myRatingFormat = "My rating: %1\$s",
            imdbFormat = "IMDb %1\$s",
            watchedLabel = "Watched",
            likedLabel = "Liked",
            progressLabel = "Watched 3 of 10 episodes",
        )

        assertThat(text).isEqualTo(
            "Show\nSeries\nIMDb 9.3\nWatched\nLiked\nWatched 3 of 10 episodes\n" +
                "https://www.themoviedb.org/tv/1",
        )
    }

    @Test
    fun `share text drops the imdb line when the owner hid the scores`() {
        val details = detailsWithSeasons(summary(1)).copy(
            imdbRating = ImdbRating(9.3, 600_000, "imdb"),
        )

        val text = ShareInsights.shareText(
            details = details,
            link = "https://www.themoviedb.org/tv/1",
            metaLine = "Series",
            userRating = 8.0,
            review = null,
            watched = false,
            myRatingFormat = "My rating: %1\$s",
            imdbFormat = "IMDb %1\$s",
            watchedLabel = "Watched",
            showImdbScore = false,
        )

        assertThat(text).isEqualTo("Show\nSeries\nMy rating: 8.0\nhttps://www.themoviedb.org/tv/1")
    }

    @Test
    fun `share text drops the imdb line when the stored rating is zero`() {
        val details = detailsWithSeasons(summary(1)).copy(
            imdbRating = ImdbRating(0.0, null, "imdb"),
        )

        val text = ShareInsights.shareText(
            details = details,
            link = "https://www.themoviedb.org/tv/1",
            metaLine = "Series",
            userRating = null,
            review = null,
            watched = false,
            myRatingFormat = "My rating: %1\$s",
            imdbFormat = "IMDb %1\$s",
            watchedLabel = "Watched",
        )

        assertThat(text).isEqualTo("Show\nSeries\nhttps://www.themoviedb.org/tv/1")
    }

    @Test
    fun `card body text prefers the owner review then the tagline then the overview`() {
        assertThat(ShareInsights.cardBodyText("  Mine. ", "Tagline", "Overview"))
            .isEqualTo("Mine.")
        assertThat(ShareInsights.cardBodyText("  ", " Tagline ", "Overview"))
            .isEqualTo("Tagline")
        assertThat(ShareInsights.cardBodyText(null, null, " Overview ")).isEqualTo("Overview")
        assertThat(ShareInsights.cardBodyText("", " ", null)).isNull()
        assertThat(ShareInsights.isOwnReview("Mine")).isTrue()
        assertThat(ShareInsights.isOwnReview(" ")).isFalse()
    }

    @Test
    fun `chart stats weight the average by episodes and name the best season`() {
        val points = listOf(
            SeasonRatingPoint(seasonNumber = 1, average = 8.0, episodeCount = 10),
            SeasonRatingPoint(seasonNumber = 2, average = 9.0, episodeCount = 5),
        )
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = 10.0),
                2 to EpisodeWatchState(1, 2, isWatched = true, userRating = 8.0),
                3 to EpisodeWatchState(1, 3, isWatched = true, userRating = null),
            ),
        )

        val stats = ShareInsights.chartStats(points, states)

        assertThat(stats).isNotNull()
        assertThat(stats!!.overallAverage).isWithin(0.001).of((80.0 + 45.0) / 15)
        assertThat(stats.bestSeasonNumber).isEqualTo(2)
        assertThat(stats.bestSeasonAverage).isWithin(0.001).of(9.0)
        assertThat(stats.ratedEpisodes).isEqualTo(15)
        assertThat(stats.myAverage).isWithin(0.001).of(9.0)
        assertThat(ShareInsights.chartStats(emptyList(), states)).isNull()
    }

    @Test
    fun `watched fraction stays absent until something is watched against a known total`() {
        assertThat(ShareInsights.watchedFraction(0, 10)).isNull()
        assertThat(ShareInsights.watchedFraction(3, null)).isNull()
        assertThat(ShareInsights.watchedFraction(3, 0)).isNull()
        assertThat(ShareInsights.watchedFraction(3, 12)).isWithin(0.001f).of(0.25f)
        assertThat(ShareInsights.watchedFraction(15, 12)).isWithin(0.001f).of(1f)
    }

    @Test
    fun `season rating summary sorts episodes and derives the average`() {
        val summary = DetailsInsights.seasonRatingSummary(
            mapOf(
                3 to rating(8.0),
                1 to rating(9.6),
                2 to rating(8.0),
            ),
        )

        assertThat(summary).isNotNull()
        assertThat(summary!!.points.map { it.episodeNumber }).containsExactly(1, 2, 3).inOrder()
        assertThat(summary.average).isWithin(0.001).of(8.533)
    }

    @Test
    fun `season rating summary skips unknown scores and rejects an empty season`() {
        assertThat(DetailsInsights.seasonRatingSummary(emptyMap())).isNull()
        assertThat(
            DetailsInsights.seasonRatingSummary(mapOf(1 to rating(Double.NaN))),
        ).isNull()

        val summary = DetailsInsights.seasonRatingSummary(
            mapOf(
                1 to rating(Double.NaN),
                2 to rating(7.4),
            ),
        )
        assertThat(summary!!.points.map { it.episodeNumber }).containsExactly(2)
    }

    private fun detailsWithSeasons(vararg seasons: SeasonSummary) =
        com.alfifi.tvtracker.core.domain.model.MediaDetails(
            mediaId = 1,
            mediaType = "tv",
            title = "Show",
            originalTitle = null,
            tagline = null,
            overview = null,
            posterPath = null,
            backdropPath = null,
            releaseDate = null,
            runtime = null,
            status = null,
            homepage = null,
            genres = emptyList(),
            externalIds = null,
            imdbRating = null,
            numberOfSeasons = seasons.size,
            numberOfEpisodes = seasons.sumOf { it.episodeCount },
            seasons = seasons.toList(),
            cast = emptyList(),
            crew = emptyList(),
            videos = emptyList(),
            images = emptyList(),
            recommendations = emptyList(),
            providers = emptyList(),
            networks = emptyList(),
            fetchedAt = 1L,
        )

    private fun rating(value: Double) = RatingValue(value = value, source = RatingSource.IMDB)

    @Test
    fun `next up starts at the first episode of the first unfinished season`() {
        val seasons = listOf(summary(1), summary(2))

        val next = EpisodeResume.nextUp(seasons, states = emptyMap())

        assertThat(next).isEqualTo(NextUp(seasonNumber = 1, episodeNumber = 1, episodeName = null))
    }

    @Test
    fun `next up skips a finished season and resumes at the hole`() {
        val seasons = listOf(summary(1), summary(2))
        val states = mapOf(
            1 to mapOf(1 to watched(1), 2 to watched(2)),
            2 to mapOf(1 to watched(1)),
        )

        val next = EpisodeResume.nextUp(seasons, states)

        // Season 1 is done; season 2 stopped at its first episode.
        assertThat(next?.seasonNumber).isEqualTo(2)
        assertThat(next?.episodeNumber).isEqualTo(2)
    }

    @Test
    fun `next up is nothing once every season is watched`() {
        val seasons = listOf(summary(1), summary(2))
        val states = mapOf(
            1 to mapOf(1 to watched(1), 2 to watched(2)),
            2 to mapOf(1 to watched(1), 2 to watched(2)),
        )

        assertThat(EpisodeResume.nextUp(seasons, states)).isNull()
    }

    @Test
    fun `next up ignores specials and takes the episode name when the season is loaded`() {
        val seasons = listOf(summary(0), summary(1))
        val loaded = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = listOf(episode(1, runtime = null), episode(2, runtime = null)),
            ),
        )

        val next = EpisodeResume.nextUp(seasons, states = emptyMap(), loadedEpisodes = loaded)

        assertThat(next?.seasonNumber).isEqualTo(1)
        assertThat(next?.episodeNumber).isEqualTo(1)
    }

    private fun watched(number: Int) = EpisodeWatchState(
        seasonNumber = 1,
        episodeNumber = number,
        isWatched = true,
        userRating = null,
    )

    @Test
    fun `only a dated future next episode counts as unaired`() {
        val loaded = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = listOf(
                    episode(2, 50).copy(airDate = "2999-01-01"),
                    episode(3, 50).copy(airDate = "2001-01-01"),
                    episode(4, 50),
                ),
            ),
        )
        val now = 1_700_000_000_000L

        fun unaired(season: Int, episode: Int) = SpoilerInsights.nextEpisodeUnaired(
            nextUp = NextUp(season, episode, null),
            loadedSeasons = loaded,
            now = now,
        )

        assertThat(unaired(1, 2)).isTrue()
        assertThat(unaired(1, 3)).isFalse()
        assertThat(unaired(1, 4)).isFalse()
        assertThat(unaired(1, 9)).isFalse()
        assertThat(unaired(2, 1)).isFalse()
        assertThat(
            SpoilerInsights.nextEpisodeUnaired(null, loaded, now),
        ).isFalse()
    }

    @Test
    fun `an unwatched episode is restricted, a watched one is rich`() {
        val states = mapOf(
            1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
        )

        assertThat(SpoilerInsights.isEpisodeRich(episode(1, 50), states, emptySet())).isTrue()
        assertThat(SpoilerInsights.isEpisodeRich(episode(2, 50), states, emptySet())).isFalse()
    }

    @Test
    fun `deliberately revealing an episode makes it rich for the visit`() {
        val states = mapOf(
            1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
        )
        val revealed = setOf(1 to 2)

        assertThat(SpoilerInsights.isEpisodeRich(episode(2, 50), states, revealed)).isTrue()
    }

    @Test
    fun `a hole before a watched episode is still restricted`() {
        // The rule reads the episode itself, never its position relative to the watched frontier.
        val states = mapOf(
            2 to EpisodeWatchState(1, 2, isWatched = true, userRating = null),
        )

        assertThat(SpoilerInsights.isEpisodeRich(episode(1, 50), states, emptySet())).isFalse()
    }

    @Test
    fun `specials obey the same rule as regular episodes`() {
        val special = episode(1, 50).copy(seasonNumber = 0)
        val states = mapOf(
            1 to EpisodeWatchState(0, 1, isWatched = true, userRating = null),
        )

        assertThat(SpoilerInsights.isEpisodeRich(special, states, emptySet())).isTrue()
        assertThat(SpoilerInsights.isEpisodeRich(special, emptyMap(), emptySet())).isFalse()
    }

    @Test
    fun `protection resolves override over global behind the started gate`() {
        // started = 0 disables protection whatever was chosen; otherwise the override wins.
        // Total 10 keeps every case below unfinished; an unknown total (0) never finishes it.
        for (override in listOf<Boolean?>(true, false, null)) {
            for (global in listOf(true, false)) {
                assertThat(
                    SpoilerInsights.effectiveSpoilerProtection(
                        global,
                        override,
                        watchedEpisodes = 0,
                        totalEpisodes = 10,
                    ),
                ).isFalse()
                assertThat(
                    SpoilerInsights.effectiveSpoilerProtection(
                        global,
                        override,
                        watchedEpisodes = 1,
                        totalEpisodes = 10,
                    ),
                ).isEqualTo(override ?: global)
                assertThat(
                    SpoilerInsights.effectiveSpoilerProtection(
                        global,
                        override,
                        watchedEpisodes = 1,
                        totalEpisodes = 0,
                    ),
                ).isEqualTo(override ?: global)
            }
        }
    }

    @Test
    fun `a finished regular run stands protection down whatever was chosen`() {
        // Both counts are the regular spine only (specials are in neither), so reaching the
        // total finishes the series here exactly as everywhere else: no choice re-arms it.
        for (override in listOf<Boolean?>(true, false, null)) {
            for (global in listOf(true, false)) {
                for (watched in listOf(10, 11)) {
                    assertThat(
                        SpoilerInsights.effectiveSpoilerProtection(
                            global,
                            override,
                            watchedEpisodes = watched,
                            totalEpisodes = 10,
                        ),
                    ).isFalse()
                }
            }
        }
    }

    @Test
    fun `spoiler-safe ratings keep only watched or revealed scores`() {
        val ratings = mapOf(
            1 to mapOf(1 to rating(8.0), 2 to rating(9.0), 3 to rating(7.0)),
            2 to mapOf(1 to rating(6.0)),
        )
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            ),
        )
        val revealed = setOf(2 to 1)

        val safe = SpoilerInsights.spoilerSafeRatings(ratings, states, revealed)

        assertThat(safe[1]?.keys).containsExactly(1)
        assertThat(safe[2]?.keys).containsExactly(1)
        // The season average over the safe map no longer includes the unwatched scores.
        val points = DetailsInsights.seasonRatingAverages(
            seasons = listOf(summary(1), summary(2)),
            ratings = safe,
        )
        assertThat(points.map { it.episodeCount }).containsExactly(1, 1).inOrder()
        assertThat(points.first().average).isWithin(0.001).of(8.0)
    }

    @Test
    fun `a season is complete only when its whole spine is watched`() {
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
                2 to EpisodeWatchState(1, 2, isWatched = true, userRating = null),
            ),
        )

        assertThat(SpoilerInsights.isSeasonComplete(summary(1), states)).isTrue()
        assertThat(SpoilerInsights.isSeasonComplete(summary(2), states)).isFalse()
    }

    @Test
    fun `the current watched season is the highest season with a watched episode`() {
        val details = detailsWithSeasons(summary(1), summary(2), summary(3))
        val states = mapOf(
            1 to mapOf(1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null)),
            2 to mapOf(2 to EpisodeWatchState(2, 2, isWatched = true, userRating = null)),
        )

        assertThat(SpoilerInsights.currentWatchedSeason(details, states)?.seasonNumber).isEqualTo(2)
        assertThat(SpoilerInsights.currentWatchedSeason(details, emptyMap())).isNull()
    }

    @Test
    fun `the last watched episode prefers the current season, then any loaded watched one`() {
        val loaded = listOf(
            SeasonDetails(1, null, null, null, listOf(episode(1, 50), episode(2, 50))),
            SeasonDetails(2, null, null, null, listOf(episode(1, 50).copy(seasonNumber = 2, episodeNumber = 1))),
        )
        val states = mapOf(
            1 to mapOf(
                1 to EpisodeWatchState(1, 1, isWatched = true, userRating = null),
                2 to EpisodeWatchState(1, 2, isWatched = true, userRating = null),
            ),
            2 to mapOf(
                1 to EpisodeWatchState(2, 1, isWatched = true, userRating = null),
            ),
        )

        val inSeason = SpoilerInsights.lastWatchedEpisode(loaded, states, preferredSeason = 1)
        assertThat(inSeason?.seasonNumber to inSeason?.episodeNumber).isEqualTo(1 to 2)

        val highest = SpoilerInsights.lastWatchedEpisode(loaded, states, preferredSeason = 3)
        assertThat(highest?.seasonNumber to highest?.episodeNumber).isEqualTo(2 to 1)

        assertThat(SpoilerInsights.lastWatchedEpisode(loaded, emptyMap())).isNull()
    }

    private fun summary(number: Int) = SeasonSummary(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = 2,
        numbers = listOf(1, 2),
    )

    private fun episode(number: Int, runtime: Int?) = EpisodeItem(
        episodeId = number.toLong(),
        seasonNumber = 1,
        episodeNumber = number,
        name = null,
        overview = null,
        stillPath = null,
        airDate = null,
        runtime = runtime,
    )
}
