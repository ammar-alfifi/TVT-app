package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.PersonalTitleRow
import com.alfifi.tvtracker.core.database.dao.ProfileCounts
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.api.ImdbParentsGuideApi
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.DbEpisodeItem
import com.alfifi.tvtracker.core.network.model.DbSeasonResponse
import com.alfifi.tvtracker.core.network.model.DbTitleItem
import com.alfifi.tvtracker.core.network.model.DbTitlesResponse
import com.alfifi.tvtracker.core.network.model.DbTopResponse
import com.alfifi.tvtracker.core.network.model.ImdbParentsGuideResponse
import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbProviderDto
import com.alfifi.tvtracker.core.network.model.TmdbRegionProvidersDto
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TvMazeEpisodeDto
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.IOException

@Suppress("LargeClass") // one repository contract; its fakes are private to this file.
class DetailsRepositoryImplTest {

    private val tmdbApi = StubTmdbApi()
    private val imdbApi = StubImdbRatingApi()
    private val parentsGuideApi = StubImdbParentsGuideApi()
    private val detailCacheDao = FakeDetailCacheDao()
    private val userMediaDao = FakeUserMediaDao()
    private val episodeDao = FakeEpisodeDao()
    private val favoritePersonDao = FakeFavoritePersonDao()
    private val apiCache = ApiCacheStore(FakeApiCacheDao())
    private val seasonNumberingDao = FakeSeasonNumberingDao()
    private val ratingsDao = FakeRatingsDao()
    private val numberingDbApi = NumberingDbApi()
    private val appScope = CoroutineScope(Dispatchers.Unconfined)
    private val numberingResolver = SeasonNumberingResolver(
        dbApi = numberingDbApi,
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
        imdbRatingApi = imdbApi,
        parentsGuideApi = parentsGuideApi,
        ratingsRepository = FakeRatingsRepository(),
        detailCacheDao = detailCacheDao,
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        favoritePersonDao = favoritePersonDao,
        apiCache = apiCache,
        json = Json { ignoreUnknownKeys = true },
        // No database here: the batch is exercised through the DAO stub, atomically by nature.
        transactionRunner = TransactionRunner { block -> block() },
        seasonNumberingResolver = numberingResolver,
        episodeAirDates = episodeAirDates,
        seasonNumberingDao = seasonNumberingDao,
        scope = appScope,
    )

    @Test
    fun `refresh fetches, aggregates and caches the details`() = runTest {
        tmdbApi.details = details(imdbId = "tt0111161")
        imdbApi.response = ImdbRatingResponse(rating = 9.3, votes = 100, source = "imdb_scraping_ld")
        tmdbApi.providers = providers()

        val result = repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        assertThat(result).isNotNull()
        assertThat(result?.imdbRating?.rating).isEqualTo(9.3)
        assertThat(tmdbApi.detailsCalls).isEqualTo(1)
        assertThat(detailCacheDao.rows.keys).hasSize(1)
        assertThat(repository.observeDetails(MEDIA_TYPE, MEDIA_ID).first()).isNotNull()
    }

    @Test
    fun `switching the title language refetches instead of reusing the old payload`() = runTest {
        tmdbApi.details = details(imdbId = null)

        repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)
        TmdbLanguage.update(titleLanguage = "en", posterLanguage = "en")
        try {
            repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)
        } finally {
            TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "en")
        }

        assertThat(tmdbApi.detailsCalls).isEqualTo(2)
        assertThat(detailCacheDao.rows.keys).hasSize(2)
    }

    @Test
    fun `a second refresh within the ttl is served from cache`() = runTest {
        tmdbApi.details = details(imdbId = null)

        repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)
        repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        assertThat(tmdbApi.detailsCalls).isEqualTo(1)
    }

    @Test
    fun `keeps the cached details when the network fails`() = runTest {
        tmdbApi.details = details(imdbId = null)
        repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        tmdbApi.detailsError = IOException("offline")
        val result = repository.refreshDetails(MEDIA_TYPE, MEDIA_ID, force = true)

        assertThat(result).isNotNull()
        assertThat(result?.title).isEqualTo("The Shawshank Redemption")
    }

    @Test
    fun `aggregates even when the imdb rating fails`() = runTest {
        tmdbApi.details = details(imdbId = "tt0111161")
        imdbApi.error = IOException("rating service down")

        val result = repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        assertThat(result).isNotNull()
        assertThat(result?.imdbRating).isNull()
        assertThat(result?.externalIds?.imdbId).isEqualTo("tt0111161")
    }

    @Test
    fun `the ratings folder outranks the live source on details`() = runTest {
        tmdbApi.details = details(imdbId = "tt0111161")
        val folderFake = FakeRatingsRepository(
            folderRating = RatingValue(9.9, 500, RatingSource.IMDB),
        )
        val repository = DetailsRepositoryImpl(
            tmdbApi = tmdbApi,
            imdbRatingApi = imdbApi,
            parentsGuideApi = parentsGuideApi,
            ratingsRepository = folderFake,
            detailCacheDao = detailCacheDao,
            userMediaDao = userMediaDao,
            episodeDao = episodeDao,
            favoritePersonDao = favoritePersonDao,
            apiCache = apiCache,
            json = Json { ignoreUnknownKeys = true },
            transactionRunner = TransactionRunner { block -> block() },
            seasonNumberingResolver = numberingResolver,
            episodeAirDates = episodeAirDates,
            seasonNumberingDao = seasonNumberingDao,
            scope = appScope,
        )

        val result = repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        assertThat(result?.imdbRating?.rating).isEqualTo(9.9)
        assertThat(imdbApi.calls).isEqualTo(0)
        assertThat(folderFake.rememberedTitles).hasSize(1)
    }

    @Test
    fun `attaches the region justwatch link to every provider offer`() = runTest {
        tmdbApi.details = details(imdbId = "tt0111161")
        tmdbApi.providers = TmdbTitleWatchProvidersResponse(
            results = mapOf(
                "SA" to TmdbRegionProvidersDto(
                    link = REGION_LINK,
                    flatrate = listOf(TmdbProviderDto(providerId = 8, providerName = "Apple TV")),
                ),
            ),
        )

        val result = repository.refreshDetails(MEDIA_TYPE, MEDIA_ID)

        // The chip must open the regional JustWatch offers page, never the title's own homepage.
        val appleTv = result?.providers?.firstOrNull { it.name == "Apple TV" }
        assertThat(appleTv?.link).isEqualTo(REGION_LINK)
    }

    @Test
    fun `caches each season payload`() = runTest {
        tmdbApi.seasonResponse = TmdbSeasonResponse(seasonNumber = 1)

        repository.season(MEDIA_ID, seasonNumber = 1)
        repository.season(MEDIA_ID, seasonNumber = 1)

        assertThat(tmdbApi.seasonCalls).isEqualTo(1)
        assertThat(detailCacheDao.rows).containsKey("season|278|1|ar")
    }

    @Test
    fun `a sealed season is served without a second network call`() = runTest {
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )

        repository.season(MEDIA_ID, seasonNumber = 1)
        repository.season(MEDIA_ID, seasonNumber = 1)

        // One listing fetch, no store call and no anchor calls on the second read: the seal is
        // the answer until its recheck time.
        assertThat(tmdbApi.seasonCalls).isEqualTo(1)
        assertThat(numberingDbApi.seasonCalls).isEqualTo(1)
        assertThat(seasonNumberingDao.seals.values.single().recheckAt).isNotNull()
    }

    @Test
    fun `the series episode total sums the sealed seasons and leaves specials out`() = runTest {
        tmdbApi.details = TmdbDetailsResponse(
            id = MEDIA_ID,
            name = "Show",
            numberOfEpisodes = 100,
            seasons = listOf(
                TmdbSeasonSummaryDto(id = 1, seasonNumber = 0, episodeCount = 5),
                TmdbSeasonSummaryDto(id = 2, seasonNumber = 1, episodeCount = 10),
                TmdbSeasonSummaryDto(id = 3, seasonNumber = 2, episodeCount = 10),
            ),
        )
        seasonNumberingDao.seals[Triple(MEDIA_ID, "tv", 1)] = SeasonNumberingEntity(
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
        )

        val result = repository.refreshDetails("tv", MEDIA_ID)

        // Season 0 is never part of the total; season 1 is the seal's 8, season 2 TMDB's 10.
        assertThat(result?.numberOfEpisodes).isEqualTo(18)
    }

    @Test
    fun `sealed counts are queried once per season and then served from the in-memory cache`() = runTest {
        // A 20-season show with every season sealed at 8 episodes: before the cache, every
        // details() call paid one seal + one numbers query per season (20 + 20).
        tmdbApi.details = TmdbDetailsResponse(
            id = MEDIA_ID,
            name = "Show",
            numberOfEpisodes = 200,
            seasons = (1..20).map { season ->
                TmdbSeasonSummaryDto(id = season.toLong(), seasonNumber = season, episodeCount = 10)
            },
        )
        for (season in 1..20) {
            seasonNumberingDao.seals[Triple(MEDIA_ID, "tv", season)] = SeasonNumberingEntity(
                showId = MEDIA_ID,
                mediaType = "tv",
                season = season,
                showImdbId = "tt0903747",
                source = "db",
                count = 8,
                state = "sealed",
                digest = "d$season",
                alignment = 1,
                sealedAt = 1L,
                recheckAt = Long.MAX_VALUE,
            )
            seasonNumberingDao.spines[Triple(MEDIA_ID, "tv", season)] =
                (1..8).map { EpisodeNumberEntity(MEDIA_ID, "tv", season, it) }
        }

        val sealBeforeFirst = seasonNumberingDao.sealCalls
        val numbersBeforeFirst = seasonNumberingDao.numbersCalls
        val first = repository.refreshDetails("tv", MEDIA_ID)
        val firstSealQueries = seasonNumberingDao.sealCalls - sealBeforeFirst
        val firstNumbersQueries = seasonNumberingDao.numbersCalls - numbersBeforeFirst
        val sealBeforeSecond = seasonNumberingDao.sealCalls
        val numbersBeforeSecond = seasonNumberingDao.numbersCalls
        val second = repository.refreshDetails("tv", MEDIA_ID)

        assertThat(firstSealQueries).isEqualTo(20)
        assertThat(firstNumbersQueries).isEqualTo(20)
        assertThat(seasonNumberingDao.sealCalls - sealBeforeSecond).isEqualTo(0)
        assertThat(seasonNumberingDao.numbersCalls - numbersBeforeSecond).isEqualTo(0)
        // The cached answer is the same answer: sealed counts and the recomputed total.
        assertThat(first?.numberOfEpisodes).isEqualTo(160)
        assertThat(second?.numberOfEpisodes).isEqualTo(160)
        assertThat(second?.seasons?.map { it.episodeCount }).containsExactlyElementsIn(List(20) { 8 })
        assertThat(second?.seasons?.first()?.numbers).containsExactly(1, 2, 3, 4, 5, 6, 7, 8).inOrder()
    }

    @Test
    fun `opening a season with an unchanged seal writes no row and deletes nothing`() = runTest {
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )
        repository.season(MEDIA_ID, seasonNumber = 1)
        val writesAfterSeal = seasonNumberingDao.writes
        val deletesAfterSeal = ratingsDao.deleteEpisodeCalls.size

        repository.season(MEDIA_ID, seasonNumber = 1)

        // The seal is valid: the answer comes from Room and nothing is written again.
        assertThat(seasonNumberingDao.writes).isEqualTo(writesAfterSeal)
        assertThat(ratingsDao.deleteEpisodeCalls).hasSize(deletesAfterSeal)
    }

    @Test
    fun `a changed seal drops the season's score rows inside the same transaction`() = runTest {
        seasonNumberingDao.seals[Triple(MEDIA_ID, "tv", 1)] = SeasonNumberingEntity(
            showId = MEDIA_ID,
            mediaType = "tv",
            season = 1,
            showImdbId = "tt0903747",
            source = "db",
            count = 2,
            state = "sealed",
            digest = "an-old-numbering",
            alignment = 1,
            sealedAt = 1L,
            // Expired: the next open must resolve again.
            recheckAt = 1L,
        )
        ratingsDao.putEpisodeRatings(
            listOf(
                EpisodeRatingEntity("tt0903747", 1, 1, "tt0000001", 8.0, 0L),
            ),
        )
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )

        repository.season(MEDIA_ID, seasonNumber = 1)

        // The numbers changed (2 → 3), so the old score rows describe other episodes and go,
        // in the seal's own write transaction, exactly once.
        assertThat(ratingsDao.deleteEpisodeCalls)
            .containsExactly(("tt0903747" to 1) to true)
    }

    @Test
    fun `metadata follows the spine, not the episode id stored on the row`() = runTest {
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )
        // A row written by an older mapping: number 2 carries another episode's TMDB id.
        episodeDao.upsertAll(
            listOf(
                episodeRow(season = 1, episode = 2, episodeId = 999_999L, title = "stale"),
            ),
        )

        val season = repository.season(MEDIA_ID, seasonNumber = 1)

        val two = season.episodes.first { it.episodeNumber == 2 }
        assertThat(two.name).isEqualTo("TMDB 2")
        assertThat(two.episodeId).isEqualTo(1002L)
        assertThat(season.numbers).containsExactly(1, 2, 3).inOrder()
    }

    @Test
    fun `an orphan row is shown last and never enters the spine`() = runTest {
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )
        episodeDao.upsertAll(
            listOf(episodeRow(season = 1, episode = 9, episodeId = 9009L, title = "Orphan")),
        )

        val season = repository.season(MEDIA_ID, seasonNumber = 1)

        assertThat(season.numbers).containsExactly(1, 2, 3).inOrder()
        assertThat(season.episodes.map { it.episodeNumber }).containsExactly(1, 2, 3, 9).inOrder()
        val orphan = season.episodes.last()
        assertThat(orphan.name).isEqualTo("Orphan")
        assertThat(orphan.episodeId).isEqualTo(9009L)
    }

    @Test
    fun `a store spine with a mismatched anchor keeps its numbers and drops the metadata`() = runTest {
        numberingDbApi.seasonResponse = DbSeasonResponse(
            season = 1,
            episodes = listOf(
                DbEpisodeItem(episode = 1, id = "tt0000001"),
                DbEpisodeItem(episode = 2, id = "tt0000002"),
                DbEpisodeItem(episode = 3, id = "tt0000003"),
            ),
        )
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )
        // The first anchor agrees, the last does not: a count equality would have hidden this.
        tmdbApi.episodeImdbIds[1] = "tt0000001"
        tmdbApi.episodeImdbIds[3] = "tt9999999"

        val season = repository.season(MEDIA_ID, seasonNumber = 1)

        assertThat(season.numbers).containsExactly(1, 2, 3).inOrder()
        assertThat(season.episodes.all { it.name == null }).isTrue()
        assertThat(seasonNumberingDao.seals.values.single().alignment).isEqualTo(0)
    }

    @Test
    fun `matching anchors attach the listing metadata`() = runTest {
        numberingDbApi.seasonResponse = DbSeasonResponse(
            season = 1,
            episodes = listOf(
                DbEpisodeItem(episode = 1, id = "tt0000001"),
                DbEpisodeItem(episode = 2, id = "tt0000002"),
                DbEpisodeItem(episode = 3, id = "tt0000003"),
            ),
        )
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = (1..3).map { tmdbEpisode(it) },
        )
        tmdbApi.episodeImdbIds[1] = "tt0000001"
        tmdbApi.episodeImdbIds[3] = "tt0000003"

        val season = repository.season(MEDIA_ID, seasonNumber = 1)

        assertThat(season.episodes.map { it.name }).containsExactly("TMDB 1", "TMDB 2", "TMDB 3")
        assertThat(seasonNumberingDao.seals.values.single().alignment).isEqualTo(1)
    }

    @Test
    fun `an unmatched part keeps the merged episode's face and air time only`() = runTest {
        // The store counts one episode more than TMDB, which merged the finale into one entry.
        numberingDbApi.seasonResponse = DbSeasonResponse(
            season = 1,
            episodes = listOf(
                DbEpisodeItem(episode = 1, id = "tt0000001"),
                DbEpisodeItem(episode = 2, id = "tt0000002"),
                DbEpisodeItem(episode = 3, id = "tt0000003"),
            ),
        )
        tmdbApi.seasonResponse = TmdbSeasonResponse(
            seasonNumber = 1,
            episodes = listOf(
                tmdbEpisode(1),
                tmdbEpisode(2).copy(stillPath = "/merged.jpg", airDate = "2005-05-25"),
            ),
        )
        tmdbApi.episodeImdbIds[1] = "tt0000001"
        tmdbApi.episodeImdbIds[2] = "tt0000002"

        val season = repository.season(MEDIA_ID, seasonNumber = 1)

        val part = season.episodes.single { it.episodeNumber == 3 }
        assertThat(part.name).isNull()
        assertThat(part.overview).isNull()
        assertThat(part.runtime).isNull()
        assertThat(part.episodeId).isNull()
        assertThat(part.stillPath).isEqualTo("/merged.jpg")
        assertThat(part.airDate).isEqualTo("2005-05-25")
    }

    @Test
    fun `watchlist and rating writes are persisted`() = runTest {
        val media = summary()

        repository.setInWatchlist(media, inWatchlist = true)
        repository.setRating(media, rating = 4.0)

        val stored = userMediaDao.get(MEDIA_ID, MEDIA_TYPE)
        assertThat(stored?.isInWatchlist).isTrue()
        assertThat(stored?.userRating).isEqualTo(4.0)
        assertThat(repository.observeUserState(MEDIA_ID, MEDIA_TYPE).first()?.userRating)
            .isEqualTo(4.0)
    }

    @Test
    fun `an off-grid score is snapped to a tenth at the repository`() = runTest {
        repository.setRating(summary(), rating = 8.34)
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.userRating).isEqualTo(8.3)

        repository.setEpisodeFeedback(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 3,
            episodeId = null,
            title = null,
            rating = 7.26,
            isLiked = false,
            review = null,
        )
        assertThat(episodeDao.get(MEDIA_ID, "tv", 1, 3)?.userRating).isEqualTo(7.3)
    }

    @Test
    fun `editing a rating or its sheet keeps the first rating date`() = runTest {
        val media = summary()
        repository.setRating(media, rating = 8.0)
        // Backdate the write, the way a score recorded years ago would look.
        val backdated = userMediaDao.get(MEDIA_ID, MEDIA_TYPE)
            ?.copy(ratedAt = ORIGINAL_RATING_DATE)
            ?: error("the rating write left no row")
        userMediaDao.upsert(backdated)

        // Saving the whole sheet unchanged after editing only the heart/review must not re-date it.
        repository.setPersonal(media, rating = 8.0, isLiked = true, review = "راجعتُه")
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt).isEqualTo(ORIGINAL_RATING_DATE)

        // Changing the score is still an edit of the same rating: «تقييماتي» keeps the first date.
        repository.setRating(media, rating = 8.0)
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt).isEqualTo(ORIGINAL_RATING_DATE)
        repository.setPersonal(media, rating = 9.0, isLiked = true, review = "راجعتُه")
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt).isEqualTo(ORIGINAL_RATING_DATE)

        // Clearing the score clears its date; rating again starts a fresh one.
        repository.setRating(media, rating = null)
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt).isNull()
        repository.setRating(media, rating = 7.0)
        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt)
            .isNotEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `editing a legacy rating with no recorded date does not stamp today`() = runTest {
        val media = summary()
        repository.setRating(media, rating = 8.0)
        val undated = userMediaDao.get(MEDIA_ID, MEDIA_TYPE)
            ?.copy(ratedAt = null)
            ?: error("the rating write left no row")
        userMediaDao.upsert(undated)

        repository.setPersonal(media, rating = 9.0, isLiked = false, review = null)

        assertThat(userMediaDao.get(MEDIA_ID, MEDIA_TYPE)?.ratedAt).isNull()
    }

    @Test
    fun `editing an episode score keeps its first rating date`() = runTest {
        repository.setEpisodeFeedback(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 3,
            episodeId = null,
            title = null,
            rating = 7.0,
            isLiked = false,
            review = null,
        )
        val backdated = episodeDao.get(MEDIA_ID, "tv", 1, 3)
            ?.copy(ratedAt = ORIGINAL_RATING_DATE)
            ?: error("the episode write left no row")
        episodeDao.upsertAll(listOf(backdated))

        repository.setEpisodeFeedback(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 3,
            episodeId = null,
            title = null,
            rating = 8.5,
            isLiked = true,
            review = "أفضل حلقة",
        )

        assertThat(episodeDao.get(MEDIA_ID, "tv", 1, 3)?.ratedAt).isEqualTo(ORIGINAL_RATING_DATE)
    }

    @Test
    fun `rememberTitle stores metadata without any tracking flag`() = runTest {
        repository.rememberTitle(
            summary().copy(mediaType = "tv", title = "Show", posterPath = "/show.jpg"),
        )

        val stored = userMediaDao.get(MEDIA_ID, "tv")
        assertThat(stored?.title).isEqualTo("Show")
        assertThat(stored?.posterPath).isEqualTo("/show.jpg")
        assertThat(stored?.isWatched).isFalse()
        assertThat(stored?.isInWatchlist).isFalse()
        assertThat(stored?.userRating).isNull()
    }

    @Test
    fun `episode watched toggles are persisted`() = runTest {
        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 3,
            episodeId = 999L,
            title = "Episode 3",
            watched = true,
            seasonTotal = 6,
            watchedAt = null,
            stillPath = "/still-1x3.jpg",
        )

        val stored = episodeDao.get(MEDIA_ID, "tv", 1, 3)
        assertThat(stored?.isWatched).isTrue()
        assertThat(stored?.episodeId).isEqualTo(999L)
        assertThat(stored?.seasonTotal).isEqualTo(6)
        // The profile shows the episode's own still, so the mark has to persist it.
        assertThat(stored?.stillPath).isEqualTo("/still-1x3.jpg")
        assertThat(repository.observeEpisodeStates(MEDIA_ID).first().single().isWatched).isTrue()

        // Rating the episode later must not drop the still it was marked with.
        repository.setEpisodeFeedback(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 3,
            episodeId = 999L,
            title = "Episode 3",
            rating = 7.5,
            isLiked = false,
            review = null,
        )
        assertThat(episodeDao.get(MEDIA_ID, "tv", 1, 3)?.stillPath).isEqualTo("/still-1x3.jpg")
    }

    /** A mark that never saw a listing writes a row with no id at all — never a placeholder. */
    @Test
    fun `an episode marked without an id stores no id`() = runTest {
        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 2,
            episodeNumber = 1,
            episodeId = null,
            title = null,
            watched = true,
            seasonTotal = null,
            watchedAt = null,
            stillPath = null,
        )

        assertThat(episodeDao.get(MEDIA_ID, "tv", 2, 1)?.episodeId).isNull()
    }

    /** A later write that carries no id must not erase the id an earlier listing supplied. */
    @Test
    fun `a write without an id keeps the stored one`() = runTest {
        repository.setEpisodeWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 2,
            episodeNumber = 2,
            episodeId = 4242L,
            title = "Episode 2",
            watched = true,
            seasonTotal = 8,
            watchedAt = null,
            stillPath = null,
        )

        repository.setEpisodesWatched(
            showId = MEDIA_ID,
            mediaType = "tv",
            episodes = listOf(EpisodeMark(season = 2, number = 2)),
            watched = false,
        )
        repository.setEpisodeFeedback(
            showId = MEDIA_ID,
            mediaType = "tv",
            seasonNumber = 2,
            episodeNumber = 2,
            episodeId = null,
            title = null,
            rating = 6.0,
            isLiked = true,
            review = null,
        )

        val stored = episodeDao.get(MEDIA_ID, "tv", 2, 2)
        assertThat(stored?.episodeId).isEqualTo(4242L)
        assertThat(stored?.userRating).isEqualTo(6.0)
    }

    private fun details(imdbId: String?) = TmdbDetailsResponse(
        id = MEDIA_ID,
        title = "The Shawshank Redemption",
        runtime = 142,
        externalIds = TmdbExternalIdsDto(imdbId = imdbId),
    )

    private fun providers() = TmdbTitleWatchProvidersResponse(
        results = mapOf(
            "SA" to TmdbRegionProvidersDto(
                flatrate = listOf(TmdbProviderDto(providerId = 8, providerName = "Netflix")),
            ),
        ),
    )

    private fun summary() = MediaSummary(
        mediaId = MEDIA_ID,
        mediaType = MEDIA_TYPE,
        title = "The Shawshank Redemption",
        originalTitle = null,
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = "1994-09-23",
    )

    private fun tmdbEpisode(number: Int) = TmdbEpisodeDto(
        id = 1000L + number,
        name = "TMDB $number",
        episodeNumber = number,
        seasonNumber = 1,
    )

    private fun episodeRow(
        season: Int,
        episode: Int,
        episodeId: Long?,
        title: String?,
    ) = EpisodeEntity(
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
        const val MEDIA_TYPE = "movie"
        const val REGION_LINK = "https://www.themoviedb.org/movie/278/watch?locale=SA"

        /** 2020-09-13T12:26:40Z — a date «تقييماتي» would show for an old score. */
        const val ORIGINAL_RATING_DATE = 1_600_000_000_000L
    }
}

internal class StubTmdbApi : TmdbApi {

    override suspend fun reviews(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbReviewsDto = TmdbReviewsDto()

    var details: TmdbDetailsResponse? = null
    var detailsError: Throwable? = null
    var providers = TmdbTitleWatchProvidersResponse()
    var seasonResponse = TmdbSeasonResponse(seasonNumber = 1)
    var detailsCalls = 0
    var seasonCalls = 0

    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ): TmdbDetailsResponse {
        detailsCalls++
        detailsError?.let { throw it }
        return details ?: error("details not stubbed")
    }

    override suspend fun titleArt(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
    ): TmdbDetailsResponse = details ?: error("details not stubbed")

    override suspend fun season(id: Long, season: Int, language: String): TmdbSeasonResponse {
        seasonCalls++
        return seasonResponse
    }

    override suspend fun titleWatchProviders(
        kind: String,
        id: Long,
    ): TmdbTitleWatchProvidersResponse = providers

    override suspend fun show(id: Long, language: String, appendToResponse: String): TmdbShowResponse =
        error("show not stubbed")

    override suspend fun recommendations(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbPagedResponse = error("recommendations not stubbed")

    override suspend fun discover(
        kind: String,
        language: String,
        page: Int,
        sortBy: String,
        withGenres: String?,
        withoutGenres: String?,
        providers: String?,
        watchRegion: String?,
        monetization: String?,
        releaseYear: Int?,
        airYear: Int?,
        releaseDateGte: String?,
        firstAirDateGte: String?,
        voteCountGte: Int?,
        withOriginalLanguage: String?,
        withOriginCountry: String?,
    ): TmdbPagedResponse = TmdbPagedResponse()

    override suspend fun upcomingMovies(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun trendingMovies(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun trendingSeries(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun genres(kind: String, language: String): TmdbGenreListResponse =
        TmdbGenreListResponse()

    override suspend fun watchProviders(
        kind: String,
        language: String,
        watchRegion: String,
    ): TmdbWatchProvidersResponse = TmdbWatchProvidersResponse()

    override suspend fun searchMulti(
        query: String,
        language: String,
        page: Int,
        includeAdult: Boolean,
    ): TmdbPagedResponse = TmdbPagedResponse()

    override suspend fun person(
        personId: Long,
        language: String,
        appendToResponse: String,
    ): TmdbPersonResponse = TmdbPersonResponse(id = personId, name = "Person")

    override suspend fun externalIds(kind: String, id: Long): TmdbExternalIdsDto =
        TmdbExternalIdsDto(imdbId = null)

    /** The `tt…` id TMDB publishes for an episode number; absent means «no id». */
    var episodeImdbIds = mutableMapOf<Int, String?>()

    override suspend fun episodeExternalIds(
        id: Long,
        season: Int,
        episode: Int,
    ): TmdbExternalIdsDto = TmdbExternalIdsDto(imdbId = episodeImdbIds[episode])
    override suspend fun movieImages(
        id: Long,
        languages: String
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()

    override suspend fun tvImages(id: Long, languages: String): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()

    override suspend fun seasonImages(
        id: Long,
        season: Int,
        languages: String,
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()

    override suspend fun episodeImages(
        id: Long,
        season: Int,
        episode: Int,
        languages: String,
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()

    override suspend fun personImages(id: Long): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()
}

internal class StubImdbRatingApi : ImdbRatingApi {

    var response = ImdbRatingResponse(rating = 8.0, votes = 10, source = "stub")
    var error: Throwable? = null
    var calls = 0

    override suspend fun rating(imdbId: String): ImdbRatingResponse {
        calls++
        error?.let { throw it }
        return response
    }
}

internal class StubImdbParentsGuideApi : ImdbParentsGuideApi {
    var response = ImdbParentsGuideResponse(id = "tt0111161")
    var error: Throwable? = null

    override suspend fun guide(imdbId: String): ImdbParentsGuideResponse {
        error?.let { throw it }
        return response
    }
}

internal class FakeApiCacheDao : ApiCacheDao {

    private val rows = mutableMapOf<String, ApiCacheEntity>()

    override suspend fun get(cacheKey: String): ApiCacheEntity? = rows[cacheKey]

    override fun observe(cacheKey: String): Flow<ApiCacheEntity?> = flowOf(rows[cacheKey])

    override suspend fun put(entity: ApiCacheEntity) {
        rows[entity.cacheKey] = entity
    }

    override suspend fun purgeExpired(now: Long): Int = 0

    override suspend fun clear() = rows.clear()
}

internal class FakeDetailCacheDao : DetailCacheDao {

    val rows = mutableMapOf<String, DetailCacheEntity>()

    override suspend fun get(cacheKey: String): DetailCacheEntity? = rows[cacheKey]

    override fun observe(cacheKey: String): Flow<DetailCacheEntity?> = flowOf(rows[cacheKey])

    override suspend fun put(entity: DetailCacheEntity) {
        rows[entity.cacheKey] = entity
    }

    override suspend fun allDetails(): List<DetailCacheEntity> = rows.values.toList()

    override suspend fun allSeasons(): List<DetailCacheEntity> =
        rows.values.filter { it.cacheKey.startsWith("season|") }

    override suspend fun delete(cacheKey: String) {
        rows.remove(cacheKey)
    }

    override suspend fun clear() {
        rows.clear()
    }
}

internal class FakeUserMediaDao : UserMediaDao {
    override suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity> = emptyList()

    private val rows = mutableMapOf<String, UserMediaEntity>()

    private fun key(mediaId: Long, mediaType: String) = "$mediaType-$mediaId"

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = flowOf(rows.values.toList())

    override fun observeShowShelf(): Flow<List<LibraryShowRow>> =
        flowOf(rows.values.map { it.toShowShelfRow() })
    override suspend fun recommendationSignals(): List<RecommendationSignalRow> = error("not read here")
    override suspend fun personalTitles(): List<PersonalTitleRow> = error("not read here")

    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.mediaType == mediaType && it.isInWatchlist })

    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.isInWatchlist })

    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.mediaType == mediaType && it.isWatched })

    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.isWatched })

    override fun observeRated(): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.userRating != null })

    override fun observeLiked(): Flow<List<UserMediaEntity>> =
        flowOf(rows.values.filter { it.isLiked })

    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? =
        rows[key(mediaId, mediaType)]

    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> =
        flowOf(rows[key(mediaId, mediaType)])

    override suspend fun insertNamed(entity: UserMediaEntity): Long {
        upsert(entity)
        return 1L
    }

    override suspend fun updateShowNaming(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        releaseDate: String?,
        runtimeMinutes: Int?,
        lang: String?,
        updatedAt: Long,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) {
        val current = get(mediaId, mediaType) ?: return
        upsert(
            current.copy(
                title = title,
                posterPath = posterPath ?: current.posterPath,
                backdropPath = backdropPath ?: current.backdropPath,
                releaseDate = releaseDate ?: current.releaseDate,
                runtimeMinutes = runtimeMinutes ?: current.runtimeMinutes,
                lang = lang,
                updatedAt = updatedAt
            )
        )
    }

    override suspend fun upsert(entity: UserMediaEntity) {
        rows[key(entity.mediaId, entity.mediaType)] = entity
    }

    override suspend fun delete(mediaId: Long, mediaType: String) {
        rows.remove(key(mediaId, mediaType))
    }

    override suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity> =
        rows.values.filter { it.lang == null || it.lang != language }.take(limit)

    override suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String?,
        runtimeMinutes: Int?,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) {
        rows[key(mediaId, mediaType)]?.let { row ->
            rows[key(mediaId, mediaType)] = row.copy(
                title = title,
                posterPath = posterPath,
                backdropPath = backdropPath,
                lang = language,
            )
        }
    }

    override fun observeRatedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.userRating != null && it.matches(mediaType) })

    override fun observeWatchlistCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.isInWatchlist && it.matches(mediaType) })

    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.isWatched && it.matches(mediaType) })

    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.isLiked && it.matches(mediaType) })

    override fun observeProfileCounts(): Flow<ProfileCounts> =
        flowOf(ProfileCounts(0, 0, 0, 0, 0))
}

internal class FakeEpisodeDao : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()
    override suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity> = emptyList()

    private val rows = mutableMapOf<String, EpisodeEntity>()

    private fun key(showId: Long, mediaType: String, season: Int, episode: Int) =
        "$showId-$mediaType-$season-$episode"

    override fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>> = flowOf(
        rows.values.filter { it.showId == showId }
            .sortedWith(compareBy({ it.season }, { it.episode })),
    )

    override fun observeWatched(): Flow<List<EpisodeEntity>> =
        flowOf(rows.values.filter { it.isWatched })

    override fun observeRated(): Flow<List<EpisodeEntity>> =
        flowOf(rows.values.filter { it.userRating != null })

    override fun observeRatedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.userRating != null && it.matches(mediaType) })

    override suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity? =
        rows[key(showId, mediaType, season, episode)]

    override suspend fun allWithUserData(): List<EpisodeEntity> = error("not used by the details repository")

    override suspend fun upsertAll(shown: List<EpisodeEntity>) {
        shown.forEach { rows[key(it.showId, it.mediaType, it.season, it.episode)] = it }
    }

    override suspend fun countWatched(showId: Long): Int =
        rows.values.count { it.showId == showId && it.isWatched }

    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.values.filter { it.showId == showId && it.mediaType == mediaType }

    override suspend fun watchedFor(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.values.filter { it.showId == showId && it.isWatched }

    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.isWatched && it.matches(mediaType) })

    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        flowOf(rows.values.count { it.isLiked })

    override fun observeSealedSpine(mediaType: String?): Flow<List<SpineCompletionRow>> = flowOf(
        rows.values
            .filter { it.seasonTotal != null && it.matches(mediaType) }
            .groupBy { Triple(it.showId, it.mediaType, it.season) }
            .flatMap { (key, episodes) ->
                val total = episodes.maxOf { it.seasonTotal ?: 0 }
                val watched = episodes.filter { it.isWatched }.map { it.episode }.toSet()
                (1..total).map { number ->
                    SpineCompletionRow(key.first, key.second, key.third, number, null, number in watched)
                }
            },
    )
}

internal class FakeFavoritePersonDao : FavoritePersonDao {

    private val rows = mutableMapOf<Long, FavoritePersonEntity>()

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = flowOf(rows.values.toList())

    override fun observe(personId: Long): Flow<FavoritePersonEntity?> = flowOf(rows[personId])

    override suspend fun all(): List<FavoritePersonEntity> = rows.values.toList()

    override suspend fun upsert(entity: FavoritePersonEntity) {
        rows[entity.personId] = entity
    }

    override suspend fun remove(personId: Long) {
        rows.remove(personId)
    }
}

/** The numbering store as a test configures it; an unstubbed season answers empty. */
internal class NumberingDbApi : DbApi {
    var seasonResponse: DbSeasonResponse? = null
    var seasonCalls = 0

    override suspend fun titles(ids: String): DbTitlesResponse = error("db store not used")
    override suspend fun title(id: String, kind: String?, aired: String?): DbTitleItem =
        error("db store not used")

    override suspend fun season(series: String, season: Int): DbSeasonResponse {
        seasonCalls++
        return seasonResponse ?: DbSeasonResponse(series = series, season = season)
    }

    override suspend fun top(by: String, limit: Int, min: Int): DbTopResponse = error("db store not used")
}
