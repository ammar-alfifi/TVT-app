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
import com.alfifi.tvtracker.core.network.model.TmdbImageDto
import com.alfifi.tvtracker.core.network.model.TmdbImagesDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import com.alfifi.tvtracker.core.testing.fake.FakeRankRepository
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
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
        titleArt = TitleArtLocalizer(api),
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
    fun `load failure surfaces an error and keeps the cached rows`() = runTest {
        browseDao.insertAll(listOf(item(mediaId = 99, orderIndex = 0), item(mediaId = 98, orderIndex = 1)))
        api.failure = IOException("offline")

        val result = mediator.load(LoadType.REFRESH, state())

        assertThat(result).isInstanceOf(RemoteMediator.MediatorResult.Error::class.java)
        // The banner can call this "saved content" only because a failed refresh left it intact.
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(99L, 98L).inOrder()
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
    fun `trending movies use the weekly activity trend, not the discover feed`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)

        newMediator(
            FakeRatingsRepository(),
            filters = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.TRENDING),
        ).load(LoadType.REFRESH, state())

        assertThat(api.trendingRequests).containsExactly("movie")
        assertThat(api.discoverRequests).isEmpty()
    }

    @Test
    fun `trending drill-down applies its genres and year locally`() = runTest {
        val filtered = BrowseFilters(
            kind = MediaKind.MOVIE,
            mode = BrowseMode.TRENDING,
            includedGenres = setOf(18),
            year = 2024,
        )
        api.pages[1] = TmdbPagedResponse(
            page = 1,
            totalPages = 1,
            results = listOf(
                dto(1, genres = listOf(18), releaseDate = "2024-05-01"),
                dto(2, genres = listOf(28), releaseDate = "2024-05-01"),
                dto(3, genres = listOf(18), releaseDate = "2020-05-01"),
                dto(4, genres = listOf(18, 28), releaseDate = "2024-06-01"),
            ),
        )

        mediatorFor(filtered).load(LoadType.REFRESH, state())

        assertThat(api.trendingRequests).containsExactly("movie")
        assertThat(browseDao.items.sortedBy { it.orderIndex }.map { it.mediaId })
            .containsExactly(1L, 4L).inOrder()
    }

    @Test
    fun `trending series use the series activity trend`() = runTest {
        api.pages[1] = page(page = 1, totalPages = 1, count = 1)

        newMediator(
            FakeRatingsRepository(),
            filters = BrowseFilters(kind = MediaKind.SERIES, mode = BrowseMode.TRENDING),
        ).load(LoadType.REFRESH, state())

        assertThat(api.trendingRequests).containsExactly("tv")
        assertThat(api.discoverRequests).isEmpty()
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

    @Test
    fun `an expanded ranking grid carries the same title and poster as the row above it`() = runTest {
        val rated = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.IMDB_RATED)
        api.artwork[278L] = TmdbDetailsResponse(
            id = 278L,
            title = "الخلاص من شاوشانك",
            images = TmdbImagesDto(
                posters = listOf(TmdbImageDto(filePath = "/shawshank.jpg", language = "ar")),
            ),
        )
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(
                    imdbId = "tt0111161",
                    rank = 1,
                    rating = 9.3,
                    votes = 3_000_000,
                    tmdbId = 278L,
                    title = "The Shawshank Redemption",
                    year = 1994,
                ),
            ),
        )

        newMediator(FakeRatingsRepository(), rated, ranks).load(LoadType.REFRESH, state())

        // The chart seed has an English title and no artwork; the row shows the TMDB localization,
        // so the grid has to show that same localization.
        val row = browseDao.items.single()
        assertThat(row.title).isEqualTo("الخلاص من شاوشانك")
        assertThat(row.posterPath).isEqualTo("/shawshank.jpg")
        assertThat(row.imdbRating).isEqualTo(9.3)
    }

    @Test
    fun `ranking pages honour the anime scope in both directions`() = runTest {
        // The IMDb-drill grids carry the scope too: default drops the anime entry, the Anime
        // tab keeps nothing else — and the stored row now carries its raw origin.
        api.artwork[129L] = TmdbDetailsResponse(
            id = 129L,
            title = "Spirited Away",
            genres = listOf(com.alfifi.tvtracker.core.network.model.TmdbGenreDto(16, "Animation")),
            originCountry = listOf("JP"),
            originalLanguage = "ja",
        )
        api.artwork[278L] = TmdbDetailsResponse(
            id = 278L,
            title = "The Shawshank Redemption",
            genres = listOf(com.alfifi.tvtracker.core.network.model.TmdbGenreDto(18, "Drama")),
            originCountry = listOf("US"),
            originalLanguage = "en",
        )
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(
                    imdbId = "tt0245429",
                    rank = 1,
                    rating = 8.6,
                    votes = 900_000,
                    tmdbId = 129L,
                    title = "Spirited Away",
                    year = 2001,
                ),
                GlobalRankEntry(
                    imdbId = "tt0111161",
                    rank = 2,
                    rating = 9.3,
                    votes = 3_000_000,
                    tmdbId = 278L,
                    title = "The Shawshank Redemption",
                    year = 1994,
                ),
            ),
        )

        val defaultRated = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.IMDB_RATED)
        newMediator(FakeRatingsRepository(), defaultRated, ranks).load(LoadType.REFRESH, state())
        // Both are movie entries: the Japanese animation film is ordinary animation, not anime.
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(129L, 278L).inOrder()

        browseDao.items.clear()
        val animeRated = BrowseFilters(
            kind = MediaKind.SERIES,
            mode = BrowseMode.IMDB_RATED,
            animeOnly = true,
        )
        newMediator(FakeRatingsRepository(), animeRated, ranks).load(LoadType.REFRESH, state())
        val row = browseDao.items.single()
        assertThat(row.mediaId).isEqualTo(129L)
        assertThat(row.mediaType).isEqualTo("tv")
        assertThat(row.genreIds).isEqualTo("16")
        assertThat(row.originCountries).isEqualTo("JP")
        assertThat(row.originalLanguage).isEqualTo("ja")
    }

    @Test
    fun `ranking grids honour the genre year and vote floor filters locally`() = runTest {
        // The expanded IMDb rows offer the filter sheet, and the mediator applies the
        // locally decidable filters over the chart entry and its localized card.
        val ranks = rankingPair()
        val rated = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.IMDB_RATED)

        // Included genres use the discover AND semantics: only the two-genre title passes.
        newMediator(
            FakeRatingsRepository(),
            rated.copy(includedGenres = setOf(18, 80)),
            ranks,
        ).load(LoadType.REFRESH, state())
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(240L)

        // The year filter reads the chart entry's year.
        browseDao.items.clear()
        newMediator(
            FakeRatingsRepository(),
            rated.copy(year = 1994),
            ranks,
        ).load(LoadType.REFRESH, state())
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(278L)

        // The vote floor keeps only the entry above it.
        browseDao.items.clear()
        newMediator(
            FakeRatingsRepository(),
            rated.copy(minImdbVotes = 2_500_000),
            ranks,
        ).load(LoadType.REFRESH, state())
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(278L)
    }

    @Test
    fun `a ranking row tmdb knows nothing about keeps the seed values`() = runTest {
        val rated = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.IMDB_RATED)
        val ranks = FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(
                    imdbId = "tt0111161",
                    rank = 1,
                    tmdbId = 278L,
                    title = "The Shawshank Redemption",
                    posterPath = "/seed.jpg",
                    year = 1994,
                ),
            ),
        )

        newMediator(FakeRatingsRepository(), rated, ranks).load(LoadType.REFRESH, state())

        val row = browseDao.items.single()
        assertThat(row.title).isEqualTo("The Shawshank Redemption")
        assertThat(row.posterPath).isEqualTo("/seed.jpg")
    }

    @Test
    fun `ranking appends continue the scan instead of relocalizing earlier entries`() = runTest {
        // Localization always misses in this fake (see FakeTmdbApi.titleArtFailure), so every
        // TitleArtLocalizer.localize call reaches the API exactly once and titleArtCalls counts
        // localize invocations. A fresh scan per page cost 40 + 40 + 80 = 160 calls over pages
        // 1..3 (each chunk rescanned from index 0); continuing the scan costs 40 + 0 + 40 = 80
        // — every scanned entry localized exactly once.
        api.titleArtFailure = true
        val entries = (1..120).map { index ->
            GlobalRankEntry(
                imdbId = "tt%07d".format(index),
                rank = index,
                rating = 8.0,
                votes = 1_000,
                tmdbId = 1_000L + index,
                title = "Title $index",
                year = 2000,
            )
        }
        val rated = BrowseFilters(kind = MediaKind.MOVIE, mode = BrowseMode.IMDB_RATED)
        val rankingMediator = newMediator(
            FakeRatingsRepository(),
            filters = rated,
            ranks = FakeRankRepository(ranking = entries),
        )

        rankingMediator.load(LoadType.REFRESH, state())
        val afterRefresh = api.titleArtCalls
        rankingMediator.load(LoadType.APPEND, state())
        val afterSecondPage = api.titleArtCalls
        rankingMediator.load(LoadType.APPEND, state())

        assertThat(afterRefresh).isEqualTo(40)
        // Page 2 needs no new scan: page 1's chunk already kept 40 rows.
        assertThat(afterSecondPage - afterRefresh).isEqualTo(0)
        // Page 3 localizes only the next chunk; total equals the single-pass scan of 80 entries.
        assertThat(api.titleArtCalls).isEqualTo(80)
        val stored = browseDao.items.sortedBy { it.orderIndex }
        assertThat(stored).hasSize(60)
        assertThat(stored.map { it.orderIndex }).containsExactlyElementsIn(0 until 60).inOrder()
        assertThat(stored.map { it.mediaId }.distinct()).hasSize(60)
    }

    /** Two ranked entries with localized genres: 1994 drama, 1972 drama+crime. */
    private fun rankingPair(): FakeRankRepository {
        api.artwork[278L] = TmdbDetailsResponse(
            id = 278L,
            title = "The Shawshank Redemption",
            genres = listOf(com.alfifi.tvtracker.core.network.model.TmdbGenreDto(18, "Drama")),
            originCountry = listOf("US"),
            originalLanguage = "en",
        )
        api.artwork[240L] = TmdbDetailsResponse(
            id = 240L,
            title = "The Godfather",
            genres = listOf(
                com.alfifi.tvtracker.core.network.model.TmdbGenreDto(18, "Drama"),
                com.alfifi.tvtracker.core.network.model.TmdbGenreDto(80, "Crime"),
            ),
            originCountry = listOf("US"),
            originalLanguage = "en",
        )
        return FakeRankRepository(
            ranking = listOf(
                GlobalRankEntry(
                    imdbId = "tt0111161",
                    rank = 1,
                    rating = 9.3,
                    votes = 3_000_000,
                    tmdbId = 278L,
                    title = "The Shawshank Redemption",
                    year = 1994,
                ),
                GlobalRankEntry(
                    imdbId = "tt0068646",
                    rank = 2,
                    rating = 9.2,
                    votes = 2_000_000,
                    tmdbId = 240L,
                    title = "The Godfather",
                    year = 1972,
                ),
            ),
        )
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
        titleArt = TitleArtLocalizer(api),
        clock = clock,
    )

    private fun state(): PagingState<Int, BrowseItemEntity> =
        PagingState(pages = emptyList(), anchorPosition = null, config = PagingConfig(20), leadingPlaceholderCount = 0)

    private fun mediatorFor(filters: BrowseFilters) = BrowseRemoteMediator(
        filters = filters,
        tmdbApi = api,
        browseDao = browseDao,
        remoteKeyDao = remoteKeyDao,
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = FakeRatingsRepository(),
        rankRepository = FakeRankRepository(),
        titleArt = TitleArtLocalizer(api),
        clock = clock,
    )

    private fun dto(
        id: Long,
        genres: List<Int> = listOf(28),
        countries: List<String> = listOf("US"),
        language: String? = "en",
        popularity: Double? = null,
        voteCount: Int? = null,
        releaseDate: String? = null,
    ) = TmdbMediaDto(
        id = id,
        title = "Title $id",
        genreIds = genres,
        originCountry = countries,
        originalLanguage = language,
        popularity = popularity,
        voteCount = voteCount,
        releaseDate = releaseDate,
    )

    private fun animeDto(id: Long, popularity: Double? = null, voteCount: Int? = null) =
        dto(
            id,
            genres = listOf(16, 10759),
            countries = listOf("JP"),
            language = "ja",
            popularity = popularity,
            voteCount = voteCount,
        )

    @Test
    fun `default isolation drops anime series alone and backfills the page without gaps or duplicates`() = runTest {
        // Page 1: 2 Japanese anime series + 1 US cartoon series + 17 action. Only the anime
        // series are isolated from the Series category; non-Japanese animation stays and the
        // visible page is backfilled from page 2.
        val series = BrowseFilters(kind = MediaKind.SERIES)
        api.pages[1] = TmdbPagedResponse(
            page = 1,
            totalPages = 3,
            results = listOf(animeDto(1), animeDto(2), dto(3, genres = listOf(16))) +
                (100L..116L).map { dto(it) },
        )
        api.pages[2] = TmdbPagedResponse(
            page = 2,
            totalPages = 3,
            results = (200L..219L).map { dto(it) },
        )

        mediatorFor(series).load(LoadType.REFRESH, state())

        val stored = browseDao.items.sortedBy { it.orderIndex }
        assertThat(stored.map { it.mediaId }).doesNotContain(1L)
        assertThat(stored.map { it.mediaId }).doesNotContain(2L)
        assertThat(stored.map { it.mediaId }).contains(3L)
        // Backfilled from page 2: the visible page is full again, positions are continuous.
        assertThat(api.calls).containsExactly(1, 2).inOrder()
        assertThat(stored.map { it.orderIndex }).containsExactlyElementsIn(0 until stored.size)
        assertThat(stored.map { it.mediaId }.distinct()).hasSize(stored.size)
        assertThat(remoteKeyDao.get(series.label)?.nextPage).isEqualTo(3)
    }

    @Test
    fun `japanese animation films stay in Movies as ordinary animation`() = runTest {
        val movies = BrowseFilters(
            kind = MediaKind.MOVIE,
            includedGenres = setOf(BrowseFilters.ANIMATION_GENRE_ID),
        )
        api.pages[1] = TmdbPagedResponse(
            page = 1,
            totalPages = 1,
            results = listOf(animeDto(1), dto(3, genres = listOf(16))),
        )

        mediatorFor(movies).load(LoadType.REFRESH, state())

        // Both are films: Japanese animation is animation here, never the Anime category.
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(1L, 3L).inOrder()
    }

    @Test
    fun `the anime most-voted drill-down uses the shared TMDB vote order across both scopes`() = runTest {
        val votes = BrowseFilters(
            kind = MediaKind.SERIES,
            mode = BrowseMode.IMDB_VOTED,
            sort = SortOption.POPULARITY,
            animeOnly = true,
        )
        api.byLanguage["ja"] = TmdbPagedResponse(
            page = 1,
            totalPages = 2,
            results = listOf(
                animeDto(1, voteCount = 900),
                animeDto(2, voteCount = 600),
            ),
        )
        api.pages[1] = TmdbPagedResponse(
            page = 1,
            totalPages = 2,
            results = listOf(
                dto(4, genres = listOf(16), countries = listOf("JP"), language = "ja", voteCount = 700),
            ),
        )

        mediatorFor(votes).load(LoadType.REFRESH, state())

        assertThat(api.discoverRequests).hasSize(2)
        assertThat(api.discoverRequests.map { it.sortBy })
            .containsExactly("vote_count.desc", "vote_count.desc")
        assertThat(api.discoverRequests.map { it.withOriginalLanguage })
            .containsExactly("ja", null).inOrder()
        assertThat(api.discoverRequests.map { it.withOriginCountry })
            .containsExactly(null, "JP").inOrder()
        assertThat(api.discoverRequests.map { it.withGenres }).containsExactly("16", "16")
        assertThat(api.discoverRequests.all { it.voteCountGte == 500 }).isTrue()
        // Merged across both scopes and sorted by TMDB vote count: the same order as the row.
        assertThat(browseDao.items.sortedBy { it.orderIndex }.map { it.mediaId })
            .containsExactly(1L, 4L, 2L).inOrder()
    }

    @Test
    fun `the pure anime scope asks the server for japanese animation and keeps only anime`() = runTest {
        val scoped = BrowseFilters(kind = MediaKind.SERIES, animeOnly = true)
        api.pages[1] = TmdbPagedResponse(
            page = 1,
            totalPages = 1,
            results = listOf(
                animeDto(1),
                dto(3, genres = listOf(16)),
                dto(4, genres = listOf(18), countries = listOf("JP"), language = "ja"),
            ),
        )

        mediatorFor(scoped).load(LoadType.REFRESH, state())

        // Both sides of the classification OR are asked: the ja-language query and the
        // JP-origin query (a JP work in another language must still be fetched).
        assertThat(api.discoverRequests.map { it.withOriginalLanguage })
            .containsExactly("ja", null).inOrder()
        assertThat(api.discoverRequests.map { it.withOriginCountry })
            .containsExactly(null, "JP").inOrder()
        assertThat(api.discoverRequests.first().withGenres).contains("16")
        // The local predicate is the belt on the server query's braces.
        assertThat(browseDao.items.map { it.mediaId }).containsExactly(1L)
    }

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

    override suspend fun maxOrderIndex(label: String): Int? =
        items.filter { it.label == label }.maxOfOrNull { it.orderIndex }

    override suspend fun deleteStaleSmartRows(cutoff: Long) {
        items.removeAll { it.label.startsWith("smart|") && it.fetchedAt < cutoff }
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

    /** The artwork answer per TMDB id; an id that is not here answers a bare title. */
    val artwork = mutableMapOf<Long, TmdbDetailsResponse>()

    override suspend fun reviews(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbReviewsDto = TmdbReviewsDto()

    val pages = mutableMapOf<Int, TmdbPagedResponse>()

    /** Per-language discover answers; keyed by the language or origin-country query. */
    val byLanguage = mutableMapOf<String, TmdbPagedResponse>()
    val calls = mutableListOf<Int>()
    val discoverRequests = mutableListOf<DiscoverRequest>()
    val trendingRequests = mutableListOf<String>()
    var failure: Throwable? = null
    var watchProvidersResult = TmdbWatchProvidersResponse()

    /** Every titleArt lookup; with [titleArtFailure] it equals the localize() call count. */
    var titleArtCalls = 0
        private set

    /** When set, titleArt always fails, so the localizer's artwork cache never fills. */
    var titleArtFailure = false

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
        voteCountGte: Int?,
        withOriginalLanguage: String?,
        withOriginCountry: String?,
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
            voteCountGte = voteCountGte,
            withOriginalLanguage = withOriginalLanguage,
            withOriginCountry = withOriginCountry,
        )
        return byLanguage[withOriginalLanguage]?.let { languagePage ->
            calls += page
            languagePage
        } ?: respond(page)
    }

    override suspend fun upcomingMovies(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun trendingMovies(language: String, page: Int): TmdbPagedResponse {
        trendingRequests += "movie"
        return respond(page)
    }

    override suspend fun trendingSeries(language: String, page: Int): TmdbPagedResponse {
        trendingRequests += "tv"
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
        TmdbExternalIdsDto()

    override suspend fun episodeExternalIds(
        id: Long,
        season: Int,
        episode: Int,
    ): TmdbExternalIdsDto = TmdbExternalIdsDto()

    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ): TmdbDetailsResponse = TmdbDetailsResponse(id = id)

    override suspend fun titleArt(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
    ): TmdbDetailsResponse {
        titleArtCalls++
        if (titleArtFailure) throw IOException("artwork unavailable")
        return artwork[id] ?: TmdbDetailsResponse(id = id)
    }

    override suspend fun season(id: Long, season: Int, language: String): TmdbSeasonResponse =
        TmdbSeasonResponse(seasonNumber = season)

    override suspend fun titleWatchProviders(
        kind: String,
        id: Long,
    ): TmdbTitleWatchProvidersResponse = TmdbTitleWatchProvidersResponse()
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

private data class DiscoverRequest(
    val kind: String,
    val sortBy: String,
    val watchRegion: String?,
    val withGenres: String?,
    val providers: String?,
    val monetization: String? = null,
    val releaseDateGte: String? = null,
    val firstAirDateGte: String? = null,
    val voteCountGte: Int? = null,
    val withOriginalLanguage: String? = null,
    val withOriginCountry: String? = null,
)
