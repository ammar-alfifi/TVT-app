package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.detailsCacheKey
import com.alfifi.tvtracker.core.data.recommendation.RecommendationFeedback
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationReason
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ExploreRecommendationsTest {

    private val calls = TmdbCalls()
    private var rows: List<UserMediaEntity> = emptyList()
    private var ratings: Map<MediaRef, RatingValue?> = emptyMap()
    private var cachedDetails: List<DetailCacheEntity> = emptyList()
    private var episodeTaste: List<EpisodeTasteProjection> = emptyList()
    private val feedback = FakeRecommendationFeedback()
    private var rankRepository: RankRepository = unused(RankRepository::class.java)
    private var recommendationFailure: Throwable? = null
    private var discoverFailure: Throwable? = null

    private fun repository() = ExploreRepositoryImpl(
        tmdbApi = tmdbApi(),
        rankRepository = rankRepository,
        ratingsRepository = ratingsRepository(),
        titleArt = TitleArtLocalizer(tmdbApi()),
        clock = Clock.fixed(Instant.parse("2026-11-25T12:00:00Z"), ZoneOffset.UTC),
        userMediaDao = userMediaDao(),
        detailCacheDao = detailCacheDao(),
        episodeDao = episodeDao(),
        json = Json,
        feedback = feedback,
    )

    @Before
    fun setUp() {
        TmdbLanguage.update("ar", "")
    }

    @After
    fun tearDown() {
        TmdbLanguage.update("ar", "")
    }

    @Test
    fun `a new user gets trending titles without a false personalized claim`() = runTest {
        calls.trending = page(media(201), media(202), media(203))

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 3)

        assertThat(feed.personalized).isFalse()
        assertThat(feed.items.map { it.media.mediaId }).containsExactly(201L, 202L, 203L).inOrder()
        assertThat(feed.items.all { it.reason == RecommendationReason.Trending }).isTrue()
        assertThat(calls.recommendationIds).isEmpty()
        assertThat(calls.discoverKinds).isEmpty()
        assertThat(calls.trendingKinds).containsExactly("movie")
    }

    @Test
    fun `the anime most-voted chart is series only, ordered by vote count, and drops non-anime`() = runTest {
        // The votes seed holds no anime at all, so this chart is built from TMDB's own vote
        // order over series: merged across included languages by vote count, non-anime
        // filtered locally. Films never enter it — they have their own section.
        // Popularity runs opposite to votes on purpose: ordering by popularity instead of
        // vote count (the chart's one job) must fail this test.
        calls.discover = page(
            media(
                10,
                genres = listOf(16),
                countries = listOf("JP"),
                language = "ja",
                votes = 100,
                popularity = 9999.0,
            ),
            media(
                11,
                genres = listOf(16),
                countries = listOf("JP"),
                language = "ja",
                votes = 900,
                popularity = 1.0,
            ),
            media(12, genres = listOf(18), countries = listOf("US"), language = "en", votes = 5000),
        )

        rankRepository = object : RankRepository {
            override suspend fun ranking(
                by: com.alfifi.tvtracker.core.domain.model.RankBy,
                minImdbVotes: Int,
            ) = emptyList<com.alfifi.tvtracker.core.domain.model.GlobalRankEntry>()

            override suspend fun refresh(
                by: com.alfifi.tvtracker.core.domain.model.RankBy,
                minImdbVotes: Int,
            ) = emptyList<com.alfifi.tvtracker.core.domain.model.GlobalRankEntry>()

            override suspend fun works(
                by: com.alfifi.tvtracker.core.domain.model.RankBy,
                kind: MediaKind,
                limit: Int,
            ) = emptyList<com.alfifi.tvtracker.core.domain.model.GlobalRankEntry>()
        }
        val sections = repository().animeFeed().first()

        // The chart asked TMDB for animation by vote order with a vote floor, narrowed by
        // both classification inputs (language ja and origin JP now travel together).
        assertThat(calls.discoverGenres).isNotEmpty()
        assertThat(calls.discoverGenres.all { it == "16" }).isTrue()
        // Other anime sections discover by popularity; the chart's own calls are the ones
        // carrying the vote order and floor.
        assertThat(calls.discoverSorts).contains("vote_count.desc")
        val floors = calls.discoverVoteFloors.filterNotNull().map { it as Int }
        assertThat(floors).isNotEmpty()
        assertThat(floors.all { it > 0 }).isTrue()
        assertThat(calls.discoverLanguages.distinct()).containsExactly("ja", null)
        assertThat(calls.discoverCountries.distinct()).containsExactly(null, "JP")

        val chart = sections.single { it.type == ExploreSectionType.TOP_VOTED }
        // Series only: the one fake page answers every query, so each title arrives once
        // per language/country query and de-duplicates into a single series row entry.
        assertThat(chart.items.map { it.mediaId }).containsExactly(11L, 10L).inOrder()
        assertThat(chart.items.map { it.mediaType }).containsExactly("tv", "tv")
    }

    @Test
    fun `local taste drives anchors genres exclusions and explanations`() = runTest {
        rows = listOf(row(10, liked = true, rating = 9.0, genres = "28"))
        calls.recommendations[10L] = page(media(101, genres = listOf(28)), media(102, genres = listOf(18)))
        calls.discover = page(
            media(103, genres = listOf(28)),
            media(
                104,
                genres = listOf(16),
                countries = listOf("JP"),
                language = "ja",
                mediaType = "tv",
            ),
            media(105, genres = listOf(28), adult = true),
            media(10, genres = listOf(28)),
        )
        calls.trending = page(media(106, genres = listOf(18)))
        ratings = mapOf(
            MediaRef("movie", 101L) to RatingValue(8.0, source = RatingSource.IMDB),
            MediaRef("movie", 102L) to RatingValue(7.5, source = RatingSource.IMDB),
            MediaRef("movie", 103L) to RatingValue(8.5, source = RatingSource.IMDB),
        )

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 4)

        assertThat(feed.personalized).isTrue()
        // The Japanese animation film (104) is ordinary animation in the Movies feed, not anime.
        assertThat(feed.items.map { it.media.mediaId }).containsNoneOf(10L, 105L)
        assertThat(feed.items.map { it.media.mediaId }).contains(104L)
        assertThat(feed.items).hasSize(4)
        assertThat(feed.items.first().reason)
            .isEqualTo(RecommendationReason.SimilarTo("عمل محفوظ", liked = true))
        assertThat(feed.items.first().media.imdbRating).isEqualTo(8.0)
        assertThat(calls.recommendationIds).containsExactly(10L)
        assertThat(calls.discoverGenres).containsExactly("28")
    }

    @Test
    fun `a hidden title never returns to the row`() = runTest {
        rows = listOf(row(10, liked = true, genres = "28"))
        calls.recommendations[10L] = page(media(101, genres = listOf(28)), media(102, genres = listOf(28)))
        calls.discover = page(media(103, genres = listOf(28)))
        calls.trending = page(media(104, genres = listOf(28)))
        feedback.hide("movie", 101)

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 4)

        assertThat(feed.items.map { it.media.mediaId }).doesNotContain(101L)
        assertThat(feedback.hiddenKeys).contains("movie:101")
    }

    @Test
    fun `cached item to item recommendations keep the row alive offline`() = runTest {
        rows = listOf(row(10, liked = true, genres = "28"))
        cachedDetails = listOf(cachedDetails(10, "movie", media(111, genres = listOf(28))))
        recommendationFailure = IOException("offline")
        discoverFailure = IOException("offline")

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 3)

        assertThat(feed.items.map { it.media.mediaId }).contains(111L)
        assertThat(feed.items.first().reason)
            .isEqualTo(RecommendationReason.SimilarTo("عمل محفوظ", liked = true))
    }

    @Test
    fun `episode completion and ratings can establish a series taste on their own`() = runTest {
        rows = listOf(row(20, mediaType = "tv", genres = "18"))
        episodeTaste = listOf(
            EpisodeTasteProjection(
                showId = 20,
                mediaType = "tv",
                totalEpisodes = 10,
                watchedEpisodes = 9,
                topRating = 9.0,
                lastActivityAt = NOW,
            ),
        )
        calls.recommendations[20L] = page(media(201, genres = listOf(18)))
        calls.discover = page(media(202, genres = listOf(18)))
        calls.trending = page(media(203, genres = listOf(18)))

        val feed = repository().recommendations(MediaKind.SERIES, limit = 3)

        assertThat(feed.personalized).isTrue()
        assertThat(calls.recommendationIds).contains(20L)
        assertThat(feed.items).isNotEmpty()
    }

    @Test
    fun `a failed recommendation source does not erase the genre fallback`() = runTest {
        rows = listOf(row(10, liked = true, genres = "28"))
        recommendationFailure = IOException("recommendations offline")
        calls.discover = page(media(103, genres = listOf(28)))
        calls.trending = page(media(106, genres = listOf(18)))

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 3)

        assertThat(feed.items.map { it.media.mediaId }).contains(103L)
    }

    @Test
    fun `a failed discover source still leaves anchor recommendations usable`() = runTest {
        rows = listOf(row(10, rating = 8.5, genres = "28"))
        calls.recommendations[10L] = page(media(101, genres = listOf(28)))
        discoverFailure = IOException("discover offline")
        calls.trending = page(media(106, genres = listOf(18)))

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 3)

        assertThat(feed.items.map { it.media.mediaId }).contains(101L)
    }

    @Test
    fun `series recommendations use only series anchors and endpoints`() = runTest {
        rows = listOf(
            row(10, mediaType = "movie", liked = true, genres = "28"),
            row(20, mediaType = "tv", liked = true, genres = "18"),
        )
        calls.recommendations[20L] = page(media(201, genres = listOf(18)))
        calls.discover = page(media(202, genres = listOf(18)))
        calls.trending = page(media(203, genres = listOf(18)))

        val feed = repository().recommendations(MediaKind.SERIES, limit = 3)

        assertThat(feed.items).hasSize(3)
        assertThat(calls.recommendationIds).containsExactly(20L)
        assertThat(calls.recommendationKinds).containsExactly("tv")
        assertThat(calls.discoverKinds).containsExactly("tv")
        assertThat(calls.trendingKinds).containsExactly("tv")
    }

    @Test
    fun `the requested limit is respected after duplicates are removed`() = runTest {
        rows = listOf(row(10, liked = true, genres = "28"))
        calls.recommendations[10L] = page(media(101), media(102), media(103), media(104))
        calls.discover = page(media(101), media(105))
        calls.trending = page(media(106))

        val feed = repository().recommendations(MediaKind.MOVIE, limit = 2)

        assertThat(feed.items).hasSize(2)
        assertThat(feed.items.map { it.media.mediaId }).containsNoDuplicates()
    }

    private fun tmdbApi(): TmdbApi = Proxy.newProxyInstance(
        TmdbApi::class.java.classLoader,
        arrayOf(TmdbApi::class.java),
    ) { _, method, args ->
        when (method.name) {
            "recommendations" -> {
                recommendationFailure?.let { throw it }
                val id = args?.get(1) as Long
                calls.recommendationIds += id
                calls.recommendationKinds += args[0] as String
                calls.recommendations[id] ?: TmdbPagedResponse()
            }

            "discover" -> {
                discoverFailure?.let { throw it }
                calls.discoverKinds += args[0] as String
                calls.discoverGenres += args?.get(4) as? String
                calls.discoverSorts += args?.get(3) as? String
                calls.discoverVoteFloors += args?.get(13)
                calls.discoverLanguages += args?.get(14) as? String
                calls.discoverCountries += args?.get(15) as? String
                calls.discover
            }

            "trendingMovies" -> {
                calls.trendingKinds += "movie"
                calls.trending
            }

            "trendingSeries" -> {
                calls.trendingKinds += "tv"
                calls.trending
            }

            else -> error("Unexpected TMDB call: ${method.name}")
        }
    } as TmdbApi

    private var signalReads = 0
    private var fullTableReads = 0

    private fun userMediaDao(): UserMediaDao = Proxy.newProxyInstance(
        UserMediaDao::class.java.classLoader,
        arrayOf(UserMediaDao::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "recommendationSignals" -> {
                signalReads++
                rows.map { it.toSignalRow() }
            }
            // عد5: the hot path reads the ranker's columns, never the whole table.
            "observeAllRows" -> {
                fullTableReads++
                flowOf(rows)
            }
            else -> error("Unexpected DAO call: ${method.name}")
        }
    } as UserMediaDao

    /** The projection the ranker asks for, built from the same seeded rows. */
    private fun UserMediaEntity.toSignalRow() = RecommendationSignalRow(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        genres = genres,
        releaseDate = releaseDate,
        runtimeMinutes = runtimeMinutes,
        isLiked = isLiked,
        userRating = userRating,
        isWatched = isWatched,
        isInWatchlist = isInWatchlist,
        updatedAt = updatedAt,
    )

    @Test
    fun `recommendations read only the ranker's columns`() = runTest {
        rows = listOf(row(10, liked = true, genres = "28"))

        repository().recommendations(MediaKind.MOVIE, limit = 4)

        // عد5: one projected read per load, zero full-table reads.
        assertThat(signalReads).isEqualTo(1)
        assertThat(fullTableReads).isEqualTo(0)
    }

    private fun detailCacheDao(): DetailCacheDao = Proxy.newProxyInstance(
        DetailCacheDao::class.java.classLoader,
        arrayOf(DetailCacheDao::class.java),
    ) { _, method, args ->
        if (method.name == "get") {
            val key = args?.first() as String
            cachedDetails.firstOrNull { it.cacheKey == key }
        } else {
            error("Unexpected cache call: ${method.name}")
        }
    } as DetailCacheDao

    private fun episodeDao(): EpisodeDao = Proxy.newProxyInstance(
        EpisodeDao::class.java.classLoader,
        arrayOf(EpisodeDao::class.java),
    ) { _, method, _ ->
        if (method.name == "tasteSummary") episodeTaste else error("Unexpected episode call: ${method.name}")
    } as EpisodeDao

    private fun ratingsRepository(): RatingsRepository = Proxy.newProxyInstance(
        RatingsRepository::class.java.classLoader,
        arrayOf(RatingsRepository::class.java),
    ) { _, method, args ->
        if (method.name == "resolveBrowse") {
            @Suppress("UNCHECKED_CAST")
            val items = args?.first() as List<com.alfifi.tvtracker.core.domain.model.MediaSummary>
            items.associateBy { MediaRef(it.mediaType, it.mediaId) }.mapValues { (ref, _) -> ratings[ref] }
        } else {
            error("Unexpected ratings call: ${method.name}")
        }
    } as RatingsRepository

    @Suppress("UNCHECKED_CAST")
    private fun <T> unused(type: Class<T>): T = Proxy.newProxyInstance(
        type.classLoader,
        arrayOf(type),
    ) { _, method, _ -> error("Unexpected rank call: ${method.name}") } as T

    private fun page(vararg items: TmdbMediaDto) = TmdbPagedResponse(results = items.toList())

    private fun media(
        id: Long,
        genres: List<Int> = emptyList(),
        adult: Boolean = false,
        countries: List<String> = emptyList(),
        language: String? = null,
        votes: Int? = null,
        popularity: Double? = null,
        mediaType: String? = null,
    ) = TmdbMediaDto(
        id = id,
        title = "عنوان $id",
        releaseDate = "2024-01-01",
        genreIds = genres,
        adult = adult,
        originCountry = countries,
        originalLanguage = language,
        popularity = popularity ?: (votes ?: 0).toDouble(),
        voteCount = votes,
        mediaType = mediaType,
    )

    private fun cachedDetails(
        anchorId: Long,
        mediaType: String,
        vararg items: TmdbMediaDto,
    ): DetailCacheEntity {
        val payload = CachedDetailsPayload(
            details = TmdbDetailsResponse(
                id = anchorId,
                title = "anchor-$anchorId",
                recommendations = TmdbPagedResponse(results = items.toList()),
            ),
            fetchedAt = NOW,
        )
        return DetailCacheEntity(
            cacheKey = detailsCacheKey(mediaType, anchorId),
            payload = Json.encodeToString(CachedDetailsPayload.serializer(), payload),
            fetchedAt = NOW,
        )
    }

    private fun row(
        id: Long,
        mediaType: String = "movie",
        liked: Boolean = false,
        rating: Double? = null,
        genres: String? = null,
    ) = UserMediaEntity(
        mediaId = id,
        mediaType = mediaType,
        title = if (id == 10L) "عمل محفوظ" else "عمل $id",
        posterPath = null,
        backdropPath = null,
        userRating = rating,
        review = null,
        isLiked = liked,
        isInWatchlist = false,
        isWatched = rating != null,
        releaseDate = "2020-01-01",
        genres = genres,
        runtimeMinutes = 100,
        createdAt = 0,
        updatedAt = NOW,
    )

    private class TmdbCalls {
        val recommendationIds = mutableListOf<Long>()
        val recommendationKinds = mutableListOf<String>()
        val discoverKinds = mutableListOf<String>()
        val discoverGenres = mutableListOf<String?>()
        val discoverSorts = mutableListOf<String?>()
        val discoverVoteFloors = mutableListOf<Any?>()
        val discoverLanguages = mutableListOf<String?>()
        val discoverCountries = mutableListOf<String?>()
        val trendingKinds = mutableListOf<String>()
        val recommendations = mutableMapOf<Long, TmdbPagedResponse>()
        var discover = TmdbPagedResponse()
        var trending = TmdbPagedResponse()
    }

    private companion object {
        val NOW = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()
    }
}

/** The dismissal set as the repository sees it: a stable flow it reads once per load. */
private class FakeRecommendationFeedback(initial: Set<String> = emptySet()) : RecommendationFeedback {

    private val keys = MutableStateFlow(initial)
    val hiddenKeys: Set<String> get() = keys.value

    override val hidden: Flow<Set<String>> = keys

    override suspend fun hide(mediaType: String, mediaId: Long) {
        keys.value = keys.value + "$mediaType:$mediaId"
    }

    override suspend fun restore(mediaType: String, mediaId: Long) {
        keys.value = keys.value - "$mediaType:$mediaId"
    }
}
