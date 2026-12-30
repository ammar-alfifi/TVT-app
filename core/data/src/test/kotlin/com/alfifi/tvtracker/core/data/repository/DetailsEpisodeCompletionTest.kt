package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

/** Completion and reopening rules: marks after finishing, specials, and sealed spines. */
class DetailsEpisodeCompletionTest {

    private val tmdbApi = StubTmdbApi()
    private val userMediaDao = FakeUserMediaDao()
    private val episodeDao = FakeEpisodeDao()
    private val seasonNumberingDao = FakeSeasonNumberingDao()
    private val ratingsDao = FakeRatingsDao()
    private val numberingResolver = SeasonNumberingResolver(
        dbApi = NumberingDbApi(),
        tmdbApi = tmdbApi,
        ratingsRepository = FakeRatingsRepository(
            imdbIds = mapOf(MediaRef("tv", MEDIA_ID) to "tt0903747"),
        ),
        numberingDao = seasonNumberingDao,
        ratingsDao = ratingsDao,
        transactionRunner = TransactionRunner { block ->
            ratingsDao.inTransaction = { true }
            try {
                block()
            } finally {
                ratingsDao.inTransaction = { false }
            }
        },
    )
    private val episodeAirDates = object : EpisodeAirDateSource {
        override suspend fun airInfo(mediaId: Long): Map<Pair<Int, Int>, TvMazeEpisodeDto> =
            emptyMap()
    }

    private val repository = DetailsRepositoryImpl(
        tmdbApi = tmdbApi,
        imdbRatingApi = StubImdbRatingApi(),
        parentsGuideApi = StubImdbParentsGuideApi(),
        ratingsRepository = FakeRatingsRepository(),
        detailCacheDao = FakeDetailCacheDao(),
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        favoritePersonDao = FakeFavoritePersonDao(),
        apiCache = ApiCacheStore(FakeApiCacheDao()),
        json = Json { ignoreUnknownKeys = true },
        transactionRunner = TransactionRunner { block -> block() },
        seasonNumberingResolver = numberingResolver,
        episodeAirDates = episodeAirDates,
        seasonNumberingDao = seasonNumberingDao,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun `marking an episode after finishing leaves the title completed`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        episodeDao.upsertAll(listOf(episode(1, 1, 1001L, "One")))

        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeId = 1001L,
            title = "One",
            watched = true,
            seasonTotal = 2,
            watchedAt = null,
            stillPath = null,
        )

        val stored = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(stored?.isWatched).isTrue()
        // The finish declaration and its date are the user's; a later mark must not restamp them.
        assertThat(stored?.watchedAt).isEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `unmarking a special leaves the finished series completed`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        episodeDao.upsertAll(
            listOf(
                episode(0, 1, 9001L, "Special")
                    .copy(isWatched = true, watchedAt = 1L),
            ),
        )

        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 0,
            episodeNumber = 1,
            episodeId = 9001L,
            title = "Special",
            watched = false,
            seasonTotal = 1,
            watchedAt = null,
            stillPath = null,
        )

        val stored = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(stored?.isWatched).isTrue()
        assertThat(stored?.watchedAt).isEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `unmarking a row outside the sealed spine leaves the finished series completed`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        seasonNumberingDao.seals[Triple(MEDIA_ID, "tv", 1)] = SeasonNumberingEntity(
            showId = MEDIA_ID,
            mediaType = "tv",
            season = 1,
            showImdbId = null,
            source = "catalog",
            count = 2,
            state = "sealed",
            digest = "d",
            alignment = 1,
            sealedAt = 1L,
            recheckAt = Long.MAX_VALUE,
        )
        seasonNumberingDao.spines[Triple(MEDIA_ID, "tv", 1)] =
            (1..2).map { EpisodeNumberEntity(MEDIA_ID, "tv", 1, it) }
        episodeDao.upsertAll(
            listOf(
                episode(1, 9, 9009L, "Orphan")
                    .copy(isWatched = true, watchedAt = 1L),
            ),
        )

        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 9,
            episodeId = 9009L,
            title = "Orphan",
            watched = false,
            seasonTotal = 2,
            watchedAt = null,
            stillPath = null,
        )

        assertThat(userMediaDao.get(MEDIA_ID, "tv")?.isWatched).isTrue()
    }

    @Test
    fun `unmarking a counted episode leaves the completed series watched`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        episodeDao.upsertAll(
            listOf(
                episode(1, 1, 1001L, "One")
                    .copy(isWatched = true, watchedAt = 1L),
            ),
        )

        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeId = 1001L,
            title = "One",
            watched = false,
            seasonTotal = 2,
            watchedAt = null,
            stillPath = null,
        )

        val stored = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(stored?.isWatched).isTrue()
        assertThat(stored?.watchedAt).isEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `unmarking a whole season leaves the completed series watched`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        episodeDao.upsertAll(
            (1..2).map { number ->
                episode(1, number, 1000L + number, "E$number")
                    .copy(isWatched = true, watchedAt = 1L)
            },
        )

        repository.setEpisodesWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            episodes = (1..2).map { number -> EpisodeMark(season = 1, number = number) },
            watched = false,
        )

        val stored = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(stored?.isWatched).isTrue()
        assertThat(stored?.watchedAt).isEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `completion keeps an existing completion date and sets a missing flag`() = runTest {
        val show = summary().copy(mediaType = "tv", title = "Show")
        repository.setWatched(show, watched = true, watchedAt = ORIGINAL_RATING_DATE)
        episodeDao.upsertAll(
            (1..2).map { number ->
                episode(1, number, 1000L + number, "E$number")
                    .copy(isWatched = true, watchedAt = 1L)
            },
        )

        repository.completeIfAllEpisodesWatched(show, totalEpisodes = 2)

        val completed = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(completed?.isWatched).isTrue()
        assertThat(completed?.watchedAt).isEqualTo(ORIGINAL_RATING_DATE)

        repository.setWatched(show, watched = false)
        repository.completeIfAllEpisodesWatched(show, totalEpisodes = 2)

        val reflagged = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(reflagged?.isWatched).isTrue()
        assertThat(reflagged?.watchedAt).isNotNull()
    }

    private fun summary() = MediaSummary(
        mediaId = MEDIA_ID,
        mediaType = "movie",
        title = "Show",
        originalTitle = null,
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = null,
    )

    private fun episode(season: Int, episode: Int, episodeId: Long, title: String) = EpisodeEntity(
        episodeId = episodeId,
        showId = MEDIA_ID,
        mediaType = "tv",
        season = season,
        episode = episode,
        title = title,
        isWatched = false,
        watchedAt = null,
        userRating = null,
    )

    private companion object {
        const val MEDIA_ID = 278L
        const val ORIGINAL_RATING_DATE = 1_600_000_000_000L
    }
}
