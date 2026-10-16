package com.alfifi.tvtracker.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbProviderDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalPagingApi::class)
class BrowseRemoteMediatorTest {

    private val filters = BrowseFilters(kind = MediaKind.MOVIE)
    private val browseDao = FakeBrowseDao()
    private val remoteKeyDao = FakeRemoteKeyDao()
    private val api = FakeTmdbApi()
    private val clock = Clock.fixed(Instant.parse("2026-10-16T12:00:00Z"), ZoneOffset.UTC)
    private val mediator = BrowseRemoteMediator(
        filters = filters,
        tmdbApi = api,
        browseDao = browseDao,
        remoteKeyDao = remoteKeyDao,
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = FakeRatingsRepository(),
        rankRepository = FakeRankRepository(),
        clock = clock,
    )

    @Test
    fun `refresh stores the first page and the next cursor`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 3, count = 2)

        val result = mediator.load(LoadType.REFRESH, state())

        assertThat(result).isInstanceOf(RemoteMediator.MediatorResult.Success::class.java)
        assertThat((result as RemoteMediator.MediatorResult.Success).endOfPaginationReached)
            .isFalse()
        assertThat(browseDao.count(filters.label)).isEqualTo(2)
        assertThat(remoteKeyDao.get(filters.label)?.nextPage).isEqualTo(2)
        assertThat(browseDao.items.map { it.orderIndex }).containsExactly(0, 1)
    }

    @Test
    fun `refresh clears previously cached rows`() = runTest {
        browseDao.insertAll(listOf(item(mediaId = 99, orderIndex = 0), item(mediaId = 98, orderIndex = 1)))
        api.pages[1] = page(page = 1, totalPages = 1, count = 2)

        mediator.load(LoadType.REFRESH, state())

        assertThat(browseDao.count(filters.label)).isEqualTo(2)
        assertThat(browseDao.items.map { it.mediaId }).containsNoneOf(99L, 98L)
    }

    @Test
    fun `append reaches the end of pagination`() = runTest {
        remoteKeyDao.put(RemoteKeyEntity(filters.label, nextPage = 2, reachedEnd = false, createdAt = 0))
        api.pages[2] = page(page = 2, totalPages = 2, count = 2)

        val result = mediator.load(LoadType.APPEND, state())

        assertThat((result as RemoteMediator.MediatorResult.Success).endOfPaginationReached)
            .isTrue()
        assertThat(browseDao.count(filters.label)).isEqualTo(2)
        assertThat(remoteKeyDao.get(filters.label)?.nextPage).isNull()
        assertThat(remoteKeyDao.get(filters.label)?.reachedEnd).isTrue()
    }

    @Test
    fun `append is a no-op once the cursor reached the end`() = runTest {
        remoteKeyDao.put(RemoteKeyEntity(filters.label, nextPage = null, reachedEnd = true, createdAt = 0))

        val result = mediator.load(LoadType.APPEND, state())

        assertThat((result as RemoteMediator.MediatorResult.Success).endOfPaginationReached).isTrue()
        assertThat(api.calls).isEmpty()
    }

    @Test
    fun `load failure surfaces an error`() = runTest {
        api.failure = IOException("offline")

        val result = mediator.load(LoadType.REFRESH, state())

        assertThat(result).isInstanceOf(RemoteMediator.MediatorResult.Error::class.java)
    }

    @Test
    fun `initialize refreshes only when the local feed is empty`() = runTest {
        assertThat(mediator.initialize())
            .isEqualTo(RemoteMediator.InitializeAction.LAUNCH_INITIAL_REFRESH)

        browseDao.insertAll(listOf(item(mediaId = 1, orderIndex = 0)))

        assertThat(mediator.initialize())
            .isEqualTo(RemoteMediator.InitializeAction.SKIP_INITIAL_REFRESH)
    }

    @Test
    fun `trending fetches the Saudi popularity discover feed`() = runTest {
        val trending = BrowseRemoteMediator(
            filters = BrowseFilters(kind = MediaKind.SERIES, mode = BrowseMode.TRENDING),
            tmdbApi = api,
            browseDao = browseDao,
            remoteKeyDao = remoteKeyDao,
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = FakeRatingsRepository(),
            rankRepository = FakeRankRepository(),
            clock = clock,
        )
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)

        trending.load(LoadType.REFRESH, state())

        val request = api.discoverRequests.single()
        assertThat(request.kind).isEqualTo("tv")
        assertThat(request.sortBy).isEqualTo("popularity.desc")
        assertThat(request.watchRegion).isEqualTo("SA")
        assertThat(request.withGenres).isNull()
    }

    @Test
    fun `trending is limited to the biggest Saudi platforms and the last twelve months`() = runTest {
        api.watchProvidersResult = TmdbWatchProvidersResponse(
            results = listOf(
                TmdbProviderDto(providerId = 1, providerName = "A", displayPriority = 3),
                TmdbProviderDto(providerId = 2, providerName = "B", displayPriority = 1),
                TmdbProviderDto(providerId = 3, providerName = "C", displayPriority = 2),
                TmdbProviderDto(providerId = 4, providerName = "D", displayPriority = 4),
                TmdbProviderDto(providerId = 5, providerName = "E", displayPriority = 5),
                TmdbProviderDto(providerId = 6, providerName = "F", displayPriority = 6),
                TmdbProviderDto(providerId = 7, providerName = "G", displayPriority = 7),
            ),
        )
        val trending = BrowseRemoteMediator(
            filters = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.TRENDING),
            tmdbApi = api,
            browseDao = browseDao,
            remoteKeyDao = remoteKeyDao,
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = FakeRatingsRepository(),
            rankRepository = FakeRankRepository(),
            clock = clock,
        )
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)

        trending.load(LoadType.REFRESH, state())

        val request = api.discoverRequests.single()
        // Top five by display priority, not by provider id or arrival order.
        assertThat(request.providers).isEqualTo("2,3,1,4,5")
        assertThat(request.monetization).isEqualTo("flatrate")
        assertThat(request.releaseDateGte).isEqualTo("2025-10-16")
        assertThat(request.firstAirDateGte).isNull()
    }

    @Test
    fun `trending series window uses the first-air-date floor`() = runTest {
        val trending = BrowseRemoteMediator(
            filters = BrowseFilters(kind = MediaKind.SERIES, mode = BrowseMode.TRENDING),
            tmdbApi = api,
            browseDao = browseDao,
            remoteKeyDao = remoteKeyDao,
            transactionRunner = TransactionRunner { block -> block() },
            ratingsRepository = FakeRatingsRepository(),
            rankRepository = FakeRankRepository(),
            clock = clock,
        )
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)

        trending.load(LoadType.REFRESH, state())

        val request = api.discoverRequests.single()
        assertThat(request.firstAirDateGte).isEqualTo("2025-10-16")
        assertThat(request.releaseDateGte).isNull()
    }

    @Test
    fun `the page is stored by the global rank linked through the local imdb bridge`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 1, count = 3)
        val ratings = FakeRatingsRepository(
            imdbIds = mapOf(
                MediaRef(MOVIE, 101L) to "tt0000101",
                MediaRef(MOVIE, 102L) to "tt0000102",
            ),
        )
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(imdbId = "tt0000101", rank = 2),
                GlobalRankEntry(imdbId = "tt0000102", rank = 1),
            ),
        )

        newMediator(ratings, ranks = ranks).load(LoadType.REFRESH, state())

        val stored = browseDao.items.sortedBy { it.orderIndex }
        // Rank 1 first, rank 2 next, the unlinked title last in provider order.
        assertThat(stored.map { it.mediaId }).containsExactly(102L, 101L, 103L).inOrder()
        assertThat(stored.map { it.orderIndex }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun `the global ranking is asked with the query minimum as its min`() = runTest {
        val filtered = BrowseFilters(kind = MediaKind.MOVIE, minImdbVotes = 1_000)
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)
        val ranks = FakeRankRepository()

        newMediator(FakeRatingsRepository(), filters = filtered, ranks = ranks)
            .load(LoadType.REFRESH, state())

        assertThat(ranks.rankingRequests).containsExactly(RankBy.VOTES to 1_000)
    }

    @Test
    fun `a rating-sorted feed asks the score ranking`() = runTest {
        val ratingSort = BrowseFilters(kind = MediaKind.MOVIE, sort = SortOption.RATING)
        api.pages[1] = page(page = 1, totalPages = 1, count = 2)
        val ratings = FakeRatingsRepository(
            imdbIds = mapOf(
                MediaRef(MOVIE, 101L) to "tt0000101",
                MediaRef(MOVIE, 102L) to "tt0000102",
            ),
        )
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(imdbId = "tt0000101", rank = 5),
                GlobalRankEntry(imdbId = "tt0000102", rank = 1),
            ),
        )

        newMediator(ratings, ratingSort, ranks).load(LoadType.REFRESH, state())

        assertThat(ranks.rankingRequests).containsExactly(RankBy.RATING to BrowseFilters().minImdbVotes)
        assertThat(browseDao.items.sortedBy { it.orderIndex }.map { it.mediaId })
            .containsExactly(102L, 101L).inOrder()
    }

    @Test
    fun `without any ranking source the provider order stands`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 1, count = 3)
        val ratings = FakeRatingsRepository(
            browseRatings = mapOf(
                MediaRef(MOVIE, 101L) to RatingValue(9.0, votes = 50, source = RatingSource.IMDB),
                MediaRef(MOVIE, 102L) to RatingValue(6.0, votes = 9_000, source = RatingSource.IMDB),
            ),
        )

        newMediator(ratings).load(LoadType.REFRESH, state())

        assertThat(browseDao.items.sortedBy { it.orderIndex }.map { it.mediaId })
            .containsExactly(101L, 102L, 103L).inOrder()
    }

    @Test
    fun `date-sorted feeds keep the provider order`() = runTest {
        val newest = BrowseFilters(kind = MediaKind.MOVIE, sort = SortOption.NEWEST)
        api.pages[1] = page(page = 1, totalPages = 1, count = 2)
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(imdbId = "tt0000101", rank = 5),
                GlobalRankEntry(imdbId = "tt0000102", rank = 1),
            ),
        )
        val ratings = FakeRatingsRepository(
            imdbIds = mapOf(
                MediaRef(MOVIE, 101L) to "tt0000101",
                MediaRef(MOVIE, 102L) to "tt0000102",
            ),
        )

        newMediator(ratings, newest, ranks).load(LoadType.REFRESH, state())

        assertThat(ranks.rankingRequests).isEmpty()
        assertThat(browseDao.items.sortedBy { it.orderIndex }.map { it.mediaId })
            .containsExactly(101L, 102L).inOrder()
    }

    @Test
    fun `items below the minimum imdb votes are dropped at insert`() = runTest {
        val filtered = BrowseFilters(kind = MediaKind.MOVIE, minImdbVotes = 100)
        api.pages[1] = page(page = 1, totalPages = 1, count = 2)
        val ratings = FakeRatingsRepository(
            browseRatings = mapOf(
                MediaRef(MOVIE, 101L) to RatingValue(8.0, votes = 50, source = RatingSource.IMDB),
                MediaRef(MOVIE, 102L) to RatingValue(8.0, votes = 500, source = RatingSource.IMDB),
            ),
        )

        newMediator(ratings, filtered).load(LoadType.REFRESH, state())

        assertThat(browseDao.items.map { it.mediaId }).containsExactly(102L)
        assertThat(browseDao.items.single().orderIndex).isEqualTo(0)
    }

    @Test
    fun `a failed rating resolution keeps the provider order and still inserts`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 1, count = 2)
        val ratings = FakeRatingsRepository(failResolve = true)

        val result = newMediator(ratings).load(LoadType.REFRESH, state())

        assertThat(result).isInstanceOf(RemoteMediator.MediatorResult.Success::class.java)
        val stored = browseDao.items.sortedBy { it.orderIndex }
        assertThat(stored.map { it.mediaId }).containsExactly(101L, 102L).inOrder()
        assertThat(stored.map { it.imdbRating }).containsExactly(null, null)
        assertThat(stored.map { it.imdbVotes }).containsExactly(null, null)
    }

    private fun newMediator(
        ratings: RatingsRepository,
        filters: BrowseFilters = this.filters,
        ranks: RankRepository = FakeRankRepository(),
    ): BrowseRemoteMediator = BrowseRemoteMediator(
        filters = filters,
        tmdbApi = api,
        browseDao = browseDao,
        remoteKeyDao = remoteKeyDao,
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = ratings,
        rankRepository = ranks,
        clock = clock,
    )

    private fun state(): PagingState<Int, BrowseItemEntity> =
        PagingState(pages = emptyList(), anchorPosition = null, config = PagingConfig(20), leadingPlaceholderCount = 0)

    private fun page(page: Int, totalPages: Int, count: Int): TmdbPagedResponse = TmdbPagedResponse(
        page = page,
        results = (1..count).map { index ->
            TmdbMediaDto(id = (page * 100 + index).toLong(), title = "Movie $index")
        },
        totalPages = totalPages,
        totalResults = totalPages * 20,
    )

    private fun item(mediaId: Long, orderIndex: Int): BrowseItemEntity = BrowseItemEntity(
        label = filters.label,
        orderIndex = orderIndex,
        mediaId = mediaId,
        mediaType = MediaKind.MOVIE.raw,
        title = "Movie $mediaId",
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = null,
        fetchedAt = 0,
    )

    private companion object {
        val MOVIE = MediaKind.MOVIE.raw
    }
}

private class FakeBrowseDao : BrowseDao {

    val items = mutableListOf<BrowseItemEntity>()

    override fun pagingSource(label: String): PagingSource<Int, BrowseItemEntity> =
        throw UnsupportedOperationException("not used by the mediator")

    override fun observeCount(label: String): Flow<Int> = flowOf(items.count { it.label == label })

    override suspend fun count(label: String): Int = items.count { it.label == label }

    override suspend fun insertAll(items: List<BrowseItemEntity>) {
        this.items.removeAll { existing ->
            items.any {
                it.label == existing.label &&
                    it.mediaType == existing.mediaType &&
                    it.mediaId == existing.mediaId
            }
        }
        this.items.addAll(items)
    }

    override suspend fun clear(label: String) {
        items.removeAll { it.label == label }
    }

    override suspend fun deleteFrom(label: String, fromIndex: Int) {
        items.removeAll { it.label == label && it.orderIndex >= fromIndex }
    }
}

private class FakeRemoteKeyDao : RemoteKeyDao {

    private val keys = mutableMapOf<String, RemoteKeyEntity>()

    override suspend fun get(label: String): RemoteKeyEntity? = keys[label]

    override suspend fun put(entity: RemoteKeyEntity) {
        keys[entity.label] = entity
    }

    override suspend fun clear(label: String) {
        keys.remove(label)
    }
}

private class FakeTmdbApi : TmdbApi {

    val pages = mutableMapOf<Int, TmdbPagedResponse>()
    val calls = mutableListOf<Int>()
    val discoverRequests = mutableListOf<DiscoverRequest>()
    var failure: Throwable? = null
    var watchProvidersResult = TmdbWatchProvidersResponse()

    private fun respond(page: Int): TmdbPagedResponse {
        failure?.let { throw it }
        calls += page
        return pages[page] ?: TmdbPagedResponse(page = page, results = emptyList(), totalPages = page)
    }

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
    ): TmdbPagedResponse {
        discoverRequests += DiscoverRequest(
            kind = kind,
            sortBy = sortBy,
            watchRegion = watchRegion,
            withGenres = withGenres,
            providers = providers,
            monetization = monetization,
            releaseDateGte = releaseDateGte,
            firstAirDateGte = firstAirDateGte,
        )
        return respond(page)
    }

    override suspend fun genres(kind: String, language: String): TmdbGenreListResponse =
        TmdbGenreListResponse()

    override suspend fun watchProviders(
        kind: String,
        language: String,
        watchRegion: String,
    ): TmdbWatchProvidersResponse = watchProvidersResult

    override suspend fun searchMulti(
        query: String,
        language: String,
        page: Int,
        includeAdult: Boolean,
    ): TmdbPagedResponse = respond(page)

    override suspend fun person(
        personId: Long,
        language: String,
        appendToResponse: String,
    ): TmdbPersonResponse = TmdbPersonResponse(id = personId, name = "Person")

    override suspend fun externalIds(kind: String, id: Long): TmdbExternalIdsDto =
        TmdbExternalIdsDto(imdbId = null)

    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ): TmdbDetailsResponse = TmdbDetailsResponse(id = id)

    override suspend fun season(id: Long, season: Int, language: String): TmdbSeasonResponse =
        TmdbSeasonResponse(seasonNumber = season)

    override suspend fun titleWatchProviders(
        kind: String,
        id: Long,
    ): TmdbTitleWatchProvidersResponse = TmdbTitleWatchProvidersResponse()
}

private data class DiscoverRequest(
    val kind: String,
    val sortBy: String,
    val watchRegion: String?,
    val withGenres: String?,
    val providers: String?,
    val monetization: String? = null,
    val releaseDateGte: String? = null,
    val firstAirDateGte: String? = null,
)

private class FakeRankRepository(
    private val ranking: List<GlobalRankEntry> = emptyList(),
) : RankRepository {

    /** `(by, minImdbVotes)` of every `ranking` lookup the mediator made. */
    val rankingRequests = mutableListOf<Pair<RankBy, Int>>()

    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> {
        rankingRequests += by to minImdbVotes
        return ranking
    }

    override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? = ranking
}
