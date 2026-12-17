package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * The sealed-season cache bound, kept out of DetailsRepositoryImplTest (which is at the
 * detekt LargeClass threshold): opening enough shows must evict the eldest seasons.
 */
class DetailsRepositorySealedCacheEvictionTest {

    private val tmdbApi = StubTmdbApi()
    private val seasonNumberingDao = FakeSeasonNumberingDao()
    private val ratingsDao = FakeRatingsDao()
    private val numberingResolver = SeasonNumberingResolver(
        dbApi = NumberingDbApi(),
        tmdbApi = tmdbApi,
        ratingsRepository = FakeRatingsRepository(
            imdbIds = mapOf(MediaRef("tv", 1L) to "tt0903747"),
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
        userMediaDao = FakeUserMediaDao(),
        episodeDao = FakeEpisodeDao(),
        favoritePersonDao = FakeFavoritePersonDao(),
        apiCache = ApiCacheStore(FakeApiCacheDao()),
        json = Json { ignoreUnknownKeys = true },
        transactionRunner = TransactionRunner { block -> block() },
        seasonNumberingResolver = numberingResolver,
        episodeAirDates = episodeAirDates,
        seasonNumberingDao = seasonNumberingDao,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    // Regression: the sealed-season cache is bounded — opening enough other shows evicts the
    // eldest entries (LRU), so memory cannot grow without limit and an evicted show re-reads
    // Room once instead of serving stale counts forever.
    @Test
    fun `sealed cache evicts eldest seasons beyond its cap`() = runTest {
        // 14 shows x 20 sealed seasons = 280 entries > the 256 cap: the first show's seasons
        // (least recently used) must be evicted, the last show's must still be resident.
        fun seedShow(showId: Long) {
            tmdbApi.details = TmdbDetailsResponse(
                id = showId,
                name = "Show $showId",
                numberOfEpisodes = 160,
                seasons = (1..20).map { season ->
                    TmdbSeasonSummaryDto(id = season.toLong(), seasonNumber = season, episodeCount = 10)
                },
            )
            for (season in 1..20) {
                seasonNumberingDao.seals[Triple(showId, "tv", season)] = SeasonNumberingEntity(
                    showId = showId,
                    mediaType = "tv",
                    season = season,
                    showImdbId = "tt$showId",
                    source = "db",
                    count = 8,
                    state = "sealed",
                    digest = "d$season",
                    alignment = 1,
                    sealedAt = 1L,
                    recheckAt = Long.MAX_VALUE,
                )
                seasonNumberingDao.spines[Triple(showId, "tv", season)] =
                    (1..8).map { EpisodeNumberEntity(showId, "tv", season, it) }
            }
        }
        val firstShow = 900_001L
        val lastShow = firstShow + 13
        for (showId in firstShow..lastShow) {
            seedShow(showId)
            repository.refreshDetails("tv", showId)
        }

        // The last show is still cached: re-opening it pays no seal queries.
        seedShow(lastShow)
        val sealBeforeLast = seasonNumberingDao.sealCalls
        repository.refreshDetails("tv", lastShow)
        assertThat(seasonNumberingDao.sealCalls - sealBeforeLast).isEqualTo(0)

        // The first show was evicted as eldest: re-opening it re-reads its 20 seals (and
        // re-caches them, proving eviction is a re-read, not a wrong answer).
        seedShow(firstShow)
        val sealBeforeFirst = seasonNumberingDao.sealCalls
        val reopened = repository.refreshDetails("tv", firstShow)
        assertThat(seasonNumberingDao.sealCalls - sealBeforeFirst).isEqualTo(20)
        assertThat(reopened?.seasons?.map { it.episodeCount }).containsExactlyElementsIn(List(20) { 8 })
    }
}
