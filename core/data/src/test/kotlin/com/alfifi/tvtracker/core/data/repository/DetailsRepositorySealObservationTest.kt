package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Details counts must follow the numbering spine live: the first cache emission may only have
 * TMDB's counts, then the background resolve seals the seasons and the screen (and any share
 * opened from it) has to receive the corrected total without a reopen.
 */
class DetailsRepositorySealObservationTest {

    private val tmdbApi = StubTmdbApi()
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
        transactionRunner = TransactionRunner { block -> block() },
    )
    private val episodeAirDates = object : EpisodeAirDateSource {
        override suspend fun airInfo(mediaId: Long): Map<Pair<Int, Int>, TvMazeEpisodeDto> =
            emptyMap()
    }

    // A cancelled scope keeps the background backfill out of this test: the seal is inserted by
    // hand so the emission timing is deterministic.
    private val repository = DetailsRepositoryImpl(
        tmdbApi = tmdbApi,
        imdbRatingApi = StubImdbRatingApi(),
        parentsGuideApi = StubImdbParentsGuideApi(),
        ratingsRepository = FakeRatingsRepository(),
        detailCacheDao = FakeDetailCacheDao(),
        userMediaDao = FakeUserMediaDao(),
        episodeDao = FakeEpisodeDao(),
        favoritePersonDao = FakeFavoritePersonDao(),
        apiCache = ApiCacheStore(FakeApiCacheDao()),
        json = Json { ignoreUnknownKeys = true },
        transactionRunner = TransactionRunner { block -> block() },
        seasonNumberingResolver = numberingResolver,
        episodeAirDates = episodeAirDates,
        seasonNumberingDao = seasonNumberingDao,
        scope = CoroutineScope(Job().apply { cancel() }),
    )

    @Test
    fun `an arriving seal recomputes the observed series total`() = runBlocking {
        tmdbApi.details = TmdbDetailsResponse(
            id = MEDIA_ID,
            name = "Show",
            numberOfEpisodes = 100,
            seasons = listOf(
                TmdbSeasonSummaryDto(id = 1, seasonNumber = 1, episodeCount = 10),
                TmdbSeasonSummaryDto(id = 2, seasonNumber = 2, episodeCount = 10),
            ),
        )
        repository.refreshDetails("tv", MEDIA_ID)

        val first = CompletableDeferred<MediaDetails?>()
        val second = CompletableDeferred<MediaDetails?>()
        var emissions = 0
        val collector = launch(Dispatchers.Unconfined) {
            repository.observeDetails("tv", MEDIA_ID).collect { details ->
                emissions++
                if (emissions == 1) first.complete(details)
                if (emissions == 2) second.complete(details)
            }
        }

        // Before any seal: only TMDB's per-season counts are available (10 + 10).
        assertThat(withTimeout(5_000) { first.await() }?.numberOfEpisodes).isEqualTo(20)

        seasonNumberingDao.upsertSeal(
            SeasonNumberingEntity(
                showId = MEDIA_ID,
                mediaType = "tv",
                season = 1,
                showImdbId = "tt0903747",
                source = "db",
                count = 8,
                state = "sealed",
                digest = "d",
                alignment = 1,
                sealedAt = 1L,
                recheckAt = Long.MAX_VALUE,
            ),
        )

        val updated = withTimeout(5_000) { second.await() }
        assertThat(updated?.numberOfEpisodes).isEqualTo(18)
        assertThat(updated?.seasons?.first()?.episodeCount).isEqualTo(8)
        collector.cancel()
    }

    private companion object {
        const val MEDIA_ID = 1396L
    }
}
