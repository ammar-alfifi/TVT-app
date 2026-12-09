package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.network.api.CinemetaApi
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.ImdbShardApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.CinemetaMeta
import com.alfifi.tvtracker.core.network.model.CinemetaResponse
import com.alfifi.tvtracker.core.network.model.CinemetaVideoDto
import com.alfifi.tvtracker.core.network.model.DbEpisodeItem
import com.alfifi.tvtracker.core.network.model.DbImdbStats
import com.alfifi.tvtracker.core.network.model.DbSeasonResponse
import com.alfifi.tvtracker.core.network.model.DbStats
import com.alfifi.tvtracker.core.network.model.DbTitleItem
import com.alfifi.tvtracker.core.network.model.DbTitlesResponse
import com.alfifi.tvtracker.core.network.model.DbTopResponse
import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.RatingsVersionResponse
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.serializer
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Locks in the IMDb-first source chains: bulk probes the shards
 * first, the individual path probes the folder and Cinemeta concurrently with the folder winning on
 * accuracy, an un-scoreable title is left un-enriched rather than labelled with a TMDB score, and a
 * transient failure never wipes a rating we already hold.
 */
class RatingsRepositoryImplTest {

    private val tmdbApi = RatingsStubTmdbApi()
    private val shardApi = StubShardApi()
    private val cinemetaApi = StubCinemetaApi()
    private val imdbRatingApi = RatingsStubImdbRatingApi()
    private val dbApi = StubDbApi()
    private val ratingsDao = FakeRatingsDao()
    private val seasonNumberingDao = FakeSeasonNumberingDao()

    private fun repository(
        clock: Clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC),
        transactionRunner: TransactionRunner = TransactionRunner { block -> block() },
    ) = RatingsRepositoryImpl(
        tmdbApi = tmdbApi,
        shardApi = shardApi,
        cinemetaApi = cinemetaApi,
        imdbRatingApi = imdbRatingApi,
        dbApi = dbApi,
        ratingsDao = ratingsDao,
        seasonNumberingDao = seasonNumberingDao,
        clock = clock,
        transactionRunner = transactionRunner,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    // ── Bulk (browse/library) ─────────────────────────────────────────────────

    @Test
    fun `the ratings folder is the first source and neither Cinemeta nor the live proxy is called`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(9.3, 100.0))

        repository().enrichBrowse(LABEL, listOf(summary()))

        val update = ratingsDao.browseUpdates.single()
        assertThat(update.rating).isEqualTo(9.3)
        assertThat(update.source).isEqualTo(RatingSource.IMDB.raw)
        assertThat(cinemetaApi.calls).isEqualTo(0)
        assertThat(imdbRatingApi.calls).isEqualTo(0)
    }

    @Test
    fun `a folder miss is filled by Cinemeta before the live proxy`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap() // shard present but no entry for this id
        cinemetaApi.imdbRating = "9.1"

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.browseUpdates.single().rating).isEqualTo(9.1)
        assertThat(ratingsDao.browseUpdates.single().source).isEqualTo(RatingSource.IMDB.raw)
        assertThat(imdbRatingApi.calls).isEqualTo(0)
    }

    @Test
    fun `a folder and Cinemeta miss falls back to the live proxy and persists the rating`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(rating = 8.7, votes = 42, source = "json-ld")

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.browseUpdates.single().rating).isEqualTo(8.7)
        assertThat(imdbRatingApi.calls).isEqualTo(1)
    }

    @Test
    fun `every imdb source missing leaves the row untouched`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(error = "not found")

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.browseUpdates).isEmpty()
    }

    @Test
    fun `a transient total failure never wipes an existing imdb rating`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(error = "not found")

        repository().enrichBrowse(LABEL, listOf(summary(imdbRating = 9.0)))

        assertThat(ratingsDao.browseUpdates).isEmpty()
    }

    // ── Stats store (`/api/db/v1`) ────────────────────────────────────────────

    @Test
    fun `the stats store outranks the folder and Cinemeta in bulk`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        dbApi.fail = false
        dbApi.ratings[IMDB_ID] = dbItem(IMDB_ID, rating = 9.7, votes = 1234, ttl = 2_592_000L)
        // If the store were ignored, the (unstubbed) folder would fall through to Cinemeta.
        cinemetaApi.imdbRating = "9.1"

        repository().enrichBrowse(LABEL, listOf(summary()))

        val update = ratingsDao.browseUpdates.single()
        assertThat(update.rating).isEqualTo(9.7)
        assertThat(update.source).isEqualTo(RatingSource.IMDB.raw)
        assertThat(cinemetaApi.calls).isEqualTo(0)
        assertThat(imdbRatingApi.calls).isEqualTo(0)
        assertThat(ratingsDao.ratingOf(IMDB_ID)?.votes).isEqualTo(1234)
    }

    @Test
    fun `a stats store failure falls back to the existing folder chain`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        dbApi.fail = true
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(9.3, 100.0))

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.browseUpdates.single().rating).isEqualTo(9.3)
        assertThat(dbApi.titlesCalls).isEqualTo(1)
    }

    @Test
    fun `a short ttl row is re-asked after thirty minutes not seven days`() = runTest {
        val clock = MutableClock(NOW)
        shardApi.versionError = true // fall back to "now − RATING_TTL" as the freshness threshold
        val repository = repository(clock)
        dbApi.fail = false
        dbApi.ratings[IMDB_ID] = dbItem(IMDB_ID, rating = 9.4, votes = 50, ttl = 1800L, provisional = true)

        assertThat(repository.ratingFor(IMDB_ID, MOVIE)?.value).isEqualTo(9.4)
        val stored = ratingsDao.ratingOf(IMDB_ID)
        assertThat(stored?.fetchedAt).isEqualTo(NOW - RATING_TTL_MILLIS + 1_800_000L)
        assertThat(stored?.source).isEqualTo(RatingSource.IMDB.raw)
        assertThat(dbApi.titleCalls).isEqualTo(1)

        clock.millis += 29L * 60 * 1000
        assertThat(repository.ratingFor(IMDB_ID, MOVIE)?.value).isEqualTo(9.4)
        assertThat(dbApi.titleCalls).isEqualTo(1) // still inside the ttl: served from the cache

        clock.millis += 2L * 60 * 1000
        repository.ratingFor(IMDB_ID, MOVIE)
        assertThat(dbApi.titleCalls).isEqualTo(2) // ttl elapsed: the store is asked again
    }

    @Test
    fun `an unreachable version endpoint is asked once, not once per rating`() = runTest {
        val clock = MutableClock(NOW)
        shardApi.versionError = true
        val repository = repository(clock)

        repository.ratingFor(IMDB_ID, MOVIE)
        repository.ratingFor(IMDB_ID, MOVIE)
        repository.ratingFor(IMDB_ID, MOVIE)

        // The freshness test starts from `cachedVersion`, which stays null after a failure — so
        // without a separate attempt stamp every lookup re-asks a host that already refused. That
        // loop reached eleven thousand requests during one list import and exhausted the heap.
        assertThat(shardApi.versionCalls).isEqualTo(1)

        clock.millis += VERSION_RETRY_MILLIS + 1
        repository.ratingFor(IMDB_ID, MOVIE)

        assertThat(shardApi.versionCalls).isEqualTo(2) // the window elapsed: one more attempt
    }

    @Test
    fun `an unscored stats store answer never stores a rating`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        dbApi.fail = false
        dbApi.ratings[IMDB_ID] = DbTitleItem(
            id = IMDB_ID,
            stats = DbStats(imdb = null),
            reason = "awaiting_votes",
            ttl = 1800L,
        )

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.ratingOf(IMDB_ID)).isNull()
        assertThat(cinemetaApi.calls).isEqualTo(0)
        assertThat(ratingsDao.browseUpdates).isEmpty()
    }

    @Test
    fun `a sixty id refresh is split into batches of fifty`() = runTest {
        dbApi.fail = false
        val ids = (1..60).map { "tt%07d".format(it) }
        ids.forEachIndexed { index, id ->
            tmdbApi.imdbIdsById[(index + 1).toLong()] = id
            dbApi.ratings[id] = dbItem(id, rating = 8.0, votes = 100, ttl = 2_592_000L)
        }

        repository().enrichBrowse(
            LABEL,
            ids.mapIndexed { index, _ -> summary(mediaId = (index + 1).toLong()) },
        )

        assertThat(dbApi.batches.map { it.size }).containsExactly(50, 10).inOrder()
        assertThat(ratingsDao.browseUpdates).hasSize(60)
    }

    @Test
    fun `bulk enrichment stores the IMDb vote count on the browse row`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(9.3, 100.0))

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.browseUpdates.single().votes).isEqualTo(100)
    }

    @Test
    fun `resolveBrowse returns the IMDb value for every requested item`() = runTest {
        dbApi.fail = false
        tmdbApi.imdbIdsById[1L] = "tt0000001"
        tmdbApi.imdbIdsById[2L] = "tt0000002"
        dbApi.ratings["tt0000001"] = dbItem("tt0000001", rating = 8.0, votes = 10, ttl = 2_592_000L)
        dbApi.ratings["tt0000002"] = dbItem("tt0000002", rating = 9.5, votes = 500, ttl = 2_592_000L)

        val resolved = repository().resolveBrowse(listOf(summary(mediaId = 1), summary(mediaId = 2)))

        assertThat(resolved[MediaRef(MOVIE, 1)]?.value).isEqualTo(8.0)
        assertThat(resolved[MediaRef(MOVIE, 1)]?.votes).isEqualTo(10)
        assertThat(resolved[MediaRef(MOVIE, 2)]?.value).isEqualTo(9.5)
        assertThat(resolved[MediaRef(MOVIE, 2)]?.votes).isEqualTo(500)
    }

    @Test
    fun `resolveBrowse reports null for an item no imdb source can score`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(error = "not found")

        val resolved = repository().resolveBrowse(listOf(summary()))

        assertThat(resolved).containsKey(MediaRef(MOVIE, 1))
        assertThat(resolved[MediaRef(MOVIE, 1)]).isNull()
    }

    // ── Transaction safety ────────────────────────────────────────────────────

    @Test
    fun `enrichLibrary writes every library rating inside a transaction`() = runTest {
        val transactions = FlagTransactionRunner()
        ratingsDao.inTransaction = { transactions.inTransaction }
        ratingsDao.writeStates.clear()
        tmdbApi.imdbIdsById[1L] = "tt0000001"
        tmdbApi.imdbIdsById[2L] = "tt0000002"
        dbApi.fail = false
        dbApi.ratings["tt0000001"] = dbItem("tt0000001", rating = 8.0, votes = 10, ttl = 2_592_000L)
        dbApi.ratings["tt0000002"] = dbItem("tt0000002", rating = 9.0, votes = 20, ttl = 2_592_000L)

        repository(transactionRunner = transactions).enrichLibrary(
            listOf(libraryEntry(1L), libraryEntry(2L)),
        )

        val writes = ratingsDao.writeStates.filter { it.first == "updateUserMediaRating" }
        assertThat(writes).isNotEmpty()
        assertThat(writes.map { it.second }).containsExactly(true, true).inOrder()
        assertThat(transactions.runs).isGreaterThan(0)
    }

    @Test
    fun `resolveImdbIds writes every external id inside a transaction`() = runTest {
        val transactions = FlagTransactionRunner()
        ratingsDao.inTransaction = { transactions.inTransaction }
        ratingsDao.writeStates.clear()
        tmdbApi.imdbIdsById[1L] = "tt0000001"
        tmdbApi.imdbIdsById[2L] = "tt0000002"

        repository(transactionRunner = transactions).resolveBrowse(
            listOf(summary(mediaId = 1L), summary(mediaId = 2L)),
        )

        val writes = ratingsDao.writeStates.filter { it.first == "putExternalId" }
        assertThat(writes).isNotEmpty()
        assertThat(writes.map { it.second }).containsExactly(true, true).inOrder()
        assertThat(transactions.runs).isGreaterThan(0)
    }

    // ── Individual (details) ──────────────────────────────────────────────────

    @Test
    fun `ratingFor returns the folder value when Cinemeta misses`() = runTest {
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(7.5, 10.0))

        val value = repository().ratingFor(IMDB_ID, MOVIE)

        assertThat(value?.value).isEqualTo(7.5)
        assertThat(value?.votes).isEqualTo(10)
        assertThat(value?.source).isEqualTo(RatingSource.IMDB)
        assertThat(imdbRatingApi.calls).isEqualTo(0)
    }

    @Test
    fun `ratingFor prefers the folder value over Cinemeta because the folder is authoritative`() = runTest {
        cinemetaApi.imdbRating = "9.1"
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(9.3, 500.0))

        val value = repository().ratingFor(IMDB_ID, MOVIE)

        assertThat(value?.value).isEqualTo(9.3)
        assertThat(value?.votes).isEqualTo(500)
    }

    @Test
    fun `ratingFor uses Cinemeta when the folder has no entry`() = runTest {
        cinemetaApi.imdbRating = "9.1"
        shardApi.shards["61"] = emptyMap()

        val value = repository().ratingFor(IMDB_ID, MOVIE)

        assertThat(value?.value).isEqualTo(9.1)
        assertThat(value?.source).isEqualTo(RatingSource.IMDB)
        assertThat(imdbRatingApi.calls).isEqualTo(0)
    }

    @Test
    fun `ratingFor falls back to the folder when Cinemeta fails`() = runTest {
        cinemetaApi.error = true
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(7.5, 10.0))

        val value = repository().ratingFor(IMDB_ID, MOVIE)

        assertThat(value?.value).isEqualTo(7.5)
        assertThat(value?.votes).isEqualTo(10)
    }

    @Test
    fun `ratingFor is null only when every imdb source misses`() = runTest {
        shardApi.shards["61"] = emptyMap()

        assertThat(repository().ratingFor(IMDB_ID, MOVIE)).isNull()
    }

    // ── Votes contract ────────────────────────────────────────────────────────

    @Test
    fun `shard name is the last two digits of the numeric imdb id`() {
        assertThat(shardName("tt1058323")).isEqualTo("23")
        assertThat(shardName("tt0903747")).isEqualTo("47")
        assertThat(shardName("tt0111161")).isEqualTo("61")
    }

    @Test
    fun `a zero vote count from the live proxy is stored as unknown, not zero`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        // Cinemeta (through the proxy) reports "no votes" as a literal 0.
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(rating = 8.7, votes = 0, source = "cinemeta")

        repository().enrichBrowse(LABEL, listOf(summary()))

        val cached = ratingsDao.ratingOf(IMDB_ID)
        assertThat(cached?.rating).isEqualTo(8.7)
        assertThat(cached?.votes).isNull()
        assertThat(cached?.source).isEqualTo(RatingSource.IMDB.raw)
    }

    @Test
    fun `a cached zero-vote proxy rating does not block the folder from attaching the real count`() = runTest {
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(rating = 8.7, votes = 0, source = "cinemeta")
        shardApi.shards["61"] = emptyMap()

        val first = repository().ratingFor(IMDB_ID, MOVIE)
        assertThat(first?.votes).isNull()
        assertThat(ratingsDao.ratingOf(IMDB_ID)?.votes).isNull()

        // A later session: the folder now publishes the title, so its vote count must be attached
        // even though the cached proxy snapshot (votes unknown) is still fresh.
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(8.7, 12345.0))
        val second = repository().ratingFor(IMDB_ID, MOVIE)
        assertThat(second?.votes).isEqualTo(12345)
    }

    @Test
    fun `an unrecognised proxy source label is still treated as imdb`() = runTest {
        tmdbApi.imdbId = IMDB_ID
        shardApi.shards["61"] = emptyMap()
        imdbRatingApi.ratings[IMDB_ID] = ImdbRatingResponse(rating = 8.7, votes = 0, source = "some_future_mirror")

        repository().enrichBrowse(LABEL, listOf(summary()))

        assertThat(ratingsDao.ratingOf(IMDB_ID)?.source).isEqualTo(RatingSource.IMDB.raw)
    }

    @Test
    fun `a legacy cached zero-vote snapshot is re-resolved and healed from the folder`() = runTest {
        // A row written before zero was treated as unknown must not short-circuit the chain.
        ratingsDao.seed(ImdbRatingEntity(IMDB_ID, rating = 8.7, votes = 0, source = "IMDB", fetchedAt = NOW))
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(8.7, 12345.0))

        val value = repository().ratingFor(IMDB_ID, MOVIE)

        assertThat(value?.votes).isEqualTo(12345)
        assertThat(ratingsDao.ratingOf(IMDB_ID)?.votes).isEqualTo(12345)
    }

    // ── Episodes ──────────────────────────────────────────────────────────────

    @Test
    fun `episode ratings come from the folder for cached imdb ids and never Cinemeta videos`() = runTest {
        // A Cinemeta answer with misleading (TheTVDB) video scores must never be consulted here.
        cinemetaApi.error = true
        cinemetaApi.videos = listOf(CinemetaVideoDto(season = 1, episode = 1, name = "Pilot"))
        shardApi.shards["11"] = mapOf("tt0000011" to listOf(9.4, 100.0))
        // The episode ids were discovered by an earlier stats-store refresh and are already cached.
        ratingsDao.putEpisodeRatings(
            listOf(
                EpisodeRatingEntity(SHOW_ID, 1, 1, "tt0000011", rating = null, fetchedAt = 0L),
                EpisodeRatingEntity(SHOW_ID, 1, 2, "tt0000012", rating = null, fetchedAt = 0L),
            ),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(9.4)
        assertThat(ratings).doesNotContainKey(2)
        assertThat(cinemetaApi.calls).isEqualTo(0)
    }

    @Test
    fun `the season store is written to Room and outranks the folder`() = runTest {
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(
                dbEpisode(episode = 1, id = "tt0000011", rating = 9.7, votes = 500),
                dbEpisode(episode = 2, id = "tt0000012", rating = 8.4, votes = 100),
            ),
        )
        // Both legacy sources disagree; the season store must win and neither may be consulted.
        shardApi.shards["11"] = mapOf("tt0000011" to listOf(1.0, 1.0))
        ratingsDao.putEpisodeRatings(
            listOf(EpisodeRatingEntity(SHOW_ID, 1, 1, "tt0000011", rating = 2.0, fetchedAt = 0L)),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(9.7)
        assertThat(ratings[2]?.value).isEqualTo(8.4)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).map { it.rating }).containsExactly(9.7, 8.4)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
        assertThat(shardApi.shardCalls).isEqualTo(0)
    }

    @Test
    fun `an episode the store has not scored yet is answered by the live source through its id`() =
        runTest {
            // The state the store was in for a week-old episode: the id is published, the score is
            // not (`reason: awaiting_votes`, `stats.imdb: null`).
            dbApi.fail = false
            dbApi.seasons["$SHOW_ID/2"] = dbSeason(
                season = 2,
                ttl = 21_600L,
                episodes = listOf(
                    dbEpisode(episode = 1, id = "tt0000011", rating = 8.9, votes = 12_270),
                    dbEpisode(episode = 2, id = "tt0000012"),
                ),
            )
            imdbRatingApi.ratings["tt0000012"] = ImdbRatingResponse(rating = 8.7, votes = 0)

            val ratings = repository().episodeRatings(SHOW_ID, 2)

            assertThat(ratings[1]?.value).isEqualTo(8.9)
            assertThat(ratings[2]?.value).isEqualTo(8.7)
            // Saved, so the next open reads it from Room instead of asking again.
            assertThat(ratingsDao.episodeRatings(SHOW_ID, 2).map { it.rating })
                .containsExactly(8.9, 8.7)
            assertThat(imdbRatingApi.calls).isEqualTo(1)
        }

    @Test
    fun `an unscored episode the live source cannot answer keeps its id and stays blank`() = runTest {
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/2"] = dbSeason(
            season = 2,
            ttl = 21_600L,
            episodes = listOf(dbEpisode(episode = 2, id = "tt0000012")),
        )
        imdbRatingApi.ratings["tt0000012"] = ImdbRatingResponse(rating = null)

        val ratings = repository().episodeRatings(SHOW_ID, 2)

        assertThat(ratings).isEmpty()
        // The id survives, otherwise the next attempt has nothing to ask about.
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 2).map { it.imdbId }).containsExactly("tt0000012")
    }

    @Test
    fun `a season store failure falls back to the folder for known episodes`() = runTest {
        dbApi.fail = true
        shardApi.shards["11"] = mapOf("tt0000011" to listOf(9.4, 100.0))
        shardApi.shards["12"] = mapOf("tt0000012" to listOf(8.0, 50.0))
        ratingsDao.putEpisodeRatings(
            listOf(
                EpisodeRatingEntity(SHOW_ID, 1, 1, "tt0000011", rating = 1.0, fetchedAt = 0L),
                EpisodeRatingEntity(SHOW_ID, 1, 2, "tt0000012", rating = 1.0, fetchedAt = 0L),
            ),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(9.4)
        assertThat(ratings[2]?.value).isEqualTo(8.0)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
    }

    @Test
    fun `an unscored season episode keeps its id but never gets an invented score`() = runTest {
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(
                dbEpisode(episode = 1, id = "tt0000011", rating = 9.7),
                dbEpisode(episode = 2, id = "tt0000012", rating = null),
            ),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(9.7)
        assertThat(ratings).doesNotContainKey(2)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).map { it.episode }).containsExactly(1, 2)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).single { it.episode == 2 }.imdbId)
            .isEqualTo("tt0000012")
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).single { it.episode == 2 }.rating).isNull()
    }

    @Test
    fun `a season the store has no index for is bootstrapped from TMDB episode ids`() = runTest {
        // The store answers an empty season for a large share of the catalogue (Succession among
        // them). Before the bridge there was no episode id to look up, so the season stayed blank.
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(episodes = emptyList())
        tmdbApi.seasonEpisodes[1] = listOf(1, 2)
        tmdbApi.episodeIds[1] = "tt0000011"
        tmdbApi.episodeIds[2] = "tt0000012"
        shardApi.shards["11"] = mapOf("tt0000011" to listOf(9.4, 100.0))
        shardApi.shards["12"] = mapOf("tt0000012" to listOf(8.1, 80.0))

        val ratings = repository().episodeRatings(SHOW_ID, 1, TMDB_ID)

        assertThat(ratings[1]?.value).isEqualTo(9.4)
        assertThat(ratings[2]?.value).isEqualTo(8.1)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).map { it.imdbId })
            .containsExactly("tt0000011", "tt0000012")
        assertThat(tmdbApi.episodeIdCalls).isEqualTo(2)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
    }

    @Test
    fun `learning an episode id never clears a rating that is already stored`() = runTest {
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(episodes = emptyList())
        // The row already holds a score but no id; the bridge only adds the id.
        ratingsDao.putEpisodeRatings(
            listOf(EpisodeRatingEntity(SHOW_ID, 1, 1, imdbId = null, rating = 8.0, fetchedAt = 0L)),
        )
        tmdbApi.seasonEpisodes[1] = listOf(1)
        tmdbApi.episodeIds[1] = "tt0000011"
        // Neither the folder nor the live proxy can answer: the stored score must survive untouched.
        shardApi.shards["11"] = emptyMap()

        val ratings = repository().episodeRatings(SHOW_ID, 1, TMDB_ID)

        val stored = ratingsDao.episodeRatings(SHOW_ID, 1).single()
        assertThat(ratings[1]?.value).isEqualTo(8.0)
        assertThat(stored.rating).isEqualTo(8.0)
        assertThat(stored.imdbId).isEqualTo("tt0000011")
    }

    @Test
    fun `a store season whose episodes are all unscored falls through to the folder`() = runTest {
        // An empty mapping is a miss: returning it would end the chain and leave the season blank.
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(
                dbEpisode(episode = 1, id = "tt0000011", rating = null),
                dbEpisode(episode = 2, id = "tt0000012", rating = null),
            ),
        )
        ratingsDao.putEpisodeRatings(
            listOf(
                EpisodeRatingEntity(SHOW_ID, 1, 1, "tt0000011", rating = null, fetchedAt = 0L),
                EpisodeRatingEntity(SHOW_ID, 1, 2, "tt0000012", rating = null, fetchedAt = 0L),
            ),
        )
        shardApi.shards["11"] = mapOf("tt0000011" to listOf(9.4, 100.0))
        shardApi.shards["12"] = mapOf("tt0000012" to listOf(8.0, 50.0))

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(9.4)
        assertThat(ratings[2]?.value).isEqualTo(8.0)
        assertThat(shardApi.shardCalls).isEqualTo(2)
    }

    @Test
    fun `a provisional season episode honours its short ttl`() = runTest {
        val clock = MutableClock(NOW)
        shardApi.versionError = true // fall back to "now − RATING_TTL" as the freshness threshold
        val repository = repository(clock)
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(dbEpisode(episode = 1, id = "tt0000011", rating = 7.0, ttl = 1800L)),
        )

        assertThat(repository.episodeRatings(SHOW_ID, 1)[1]?.value).isEqualTo(7.0)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).single().fetchedAt)
            .isEqualTo(NOW - RATING_TTL_MILLIS + 1_800_000L)
        assertThat(dbApi.seasonCalls).isEqualTo(1)

        clock.millis += 29L * 60 * 1000
        assertThat(repository.episodeRatings(SHOW_ID, 1)[1]?.value).isEqualTo(7.0)
        assertThat(dbApi.seasonCalls).isEqualTo(1) // still inside the ttl: served from the cache

        clock.millis += 2L * 60 * 1000
        repository.episodeRatings(SHOW_ID, 1)
        assertThat(dbApi.seasonCalls).isEqualTo(2) // ttl elapsed: the store is asked again
    }

    @Test
    fun `an episode numbered zero is treated like any other`() = runTest {
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(dbEpisode(episode = 0, id = "tt0000010", rating = 6.5, votes = 10)),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[0]?.value).isEqualTo(6.5)
        assertThat(ratingsDao.episodeRatings(SHOW_ID, 1).single().episode).isEqualTo(0)
    }

    @Test
    fun `the Cinemeta video DTO never maps the TheTVDB rating field`() {
        val names = cinemetaVideoElementNames()
        assertThat(names).containsAtLeast("season", "episode", "tvdb_id")
        assertThat(names).doesNotContain("rating")
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun cinemetaVideoElementNames(): List<String> =
        CinemetaVideoDto.serializer().descriptor.elementNames.toList()

    // ── Versioning + negative cache ───────────────────────────────────────────

    @Test
    fun `the shard version is re-read only after six hours`() = runTest {
        val clock = MutableClock(NOW)
        val repository = repository(clock)
        shardApi.shards["61"] = mapOf(IMDB_ID to listOf(9.3, 100.0))

        repository.ratingFor(IMDB_ID, MOVIE)
        assertThat(shardApi.versionCalls).isEqualTo(1)

        clock.millis += 3L * 60 * 60 * 1000
        repository.ratingFor(IMDB_ID, MOVIE)
        assertThat(shardApi.versionCalls).isEqualTo(1)

        clock.millis += 4L * 60 * 60 * 1000
        repository.ratingFor(IMDB_ID, MOVIE)
        assertThat(shardApi.versionCalls).isEqualTo(2)
    }

    @Test
    fun `a negative imdb id lookup is retried only after the negative ttl`() = runTest {
        val clock = MutableClock(NOW)
        val repository = repository(clock)
        tmdbApi.imdbId = null
        shardApi.shards["61"] = emptyMap()

        repository.enrichBrowse(LABEL, listOf(summary()))
        assertThat(tmdbApi.externalIdsCalls).isEqualTo(1)

        repository.enrichBrowse(LABEL, listOf(summary()))
        assertThat(tmdbApi.externalIdsCalls).isEqualTo(1)

        clock.millis += 25L * 60 * 60 * 1000
        repository.enrichBrowse(LABEL, listOf(summary()))
        assertThat(tmdbApi.externalIdsCalls).isEqualTo(2)
    }

    @Test
    fun `cached imdb ids read the local bridge without touching the network`() = runTest {
        ratingsDao.seedExternalId(ExternalIdEntity(1L, MOVIE, "tt0000001", NOW))
        ratingsDao.seedExternalId(ExternalIdEntity(2L, MOVIE, null, NOW))

        val resolved = repository().cachedImdbIds(listOf(summary(mediaId = 1L), summary(mediaId = 2L)))

        assertThat(resolved).containsExactly(MediaRef(MOVIE, 1L), "tt0000001")
        assertThat(tmdbApi.externalIdsCalls).isEqualTo(0)
    }

    /** Runs the block inline while raising a flag the DAO reads at each write. */
    private class FlagTransactionRunner : TransactionRunner {
        var inTransaction = false
        var runs = 0

        override suspend fun run(block: suspend () -> Unit) {
            runs++
            inTransaction = true
            try {
                block()
            } finally {
                inTransaction = false
            }
        }
    }

    /** A stats-store season as `/api/db/v1/season/{series}/{season}` returns it. */
    private fun dbSeason(
        season: Int = 1,
        ttl: Long? = null,
        episodes: List<DbEpisodeItem>,
    ) = DbSeasonResponse(series = SHOW_ID, season = season, ttl = ttl, episodes = episodes)

    /** A season episode; `rating == null` reproduces the store's `stats.imdb == null`. */
    private fun dbEpisode(
        episode: Int,
        id: String? = null,
        rating: Double? = null,
        votes: Int? = null,
        ttl: Long? = null,
    ) = DbEpisodeItem(
        episode = episode,
        id = id,
        stats = DbStats(imdb = rating?.let { DbImdbStats(rating = it, votes = votes) }),
        ttl = ttl,
    )

    private companion object {
        const val IMDB_ID = "tt0111161"
        const val SHOW_ID = "tt0903747"

        /** Succession's TMDB id — the show whose season index the store does not publish. */
        const val TMDB_ID = 76_331L
        const val LABEL = "trending|movie"
        const val VERSION = 1_000L
        const val RATING_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

        /** Mirrors `RatingsRepositoryImpl.VERSION_RETRY_MILLIS`. */
        const val VERSION_RETRY_MILLIS = 15L * 60 * 1000
    }
}

/**
 * The cached-season contract: stored rows that already cover the season are answered from Room
 * alone (no TMDB, no store), and only rows that actually changed are written back.
 */
class RatingsRepositoryCachedSeasonTest {

    private val tmdbApi = RatingsStubTmdbApi()
    private val shardApi = StubShardApi()
    private val cinemetaApi = StubCinemetaApi()
    private val imdbRatingApi = RatingsStubImdbRatingApi()
    private val dbApi = StubDbApi()
    private val ratingsDao = FakeRatingsDao()
    private val seasonNumberingDao = FakeSeasonNumberingDao()

    private fun repository() = RatingsRepositoryImpl(
        tmdbApi = tmdbApi,
        shardApi = shardApi,
        cinemetaApi = cinemetaApi,
        imdbRatingApi = imdbRatingApi,
        dbApi = dbApi,
        ratingsDao = ratingsDao,
        seasonNumberingDao = seasonNumberingDao,
        clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC),
        transactionRunner = TransactionRunner { block -> block() },
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun `a stored season that does not cover the spine is asked about again`() = runTest {
        // The trap: the cached row is «fresh» for the whole seven-day window, so the episode that
        // aired afterwards was never asked about. The spine is what notices it, locally.
        seasonNumberingDao.upsertNumbers(
            listOf(
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(259_909L, "tv", 2, 1),
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(259_909L, "tv", 2, 2),
            ),
        )
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/2"] = dbSeason(
            season = 2,
            ttl = 21_600L,
            episodes = listOf(
                dbEpisode(episode = 1, id = "tt0000011", rating = 8.9, votes = 12_270),
                dbEpisode(episode = 2, id = "tt0000012"),
            ),
        )
        imdbRatingApi.ratings["tt0000012"] = ImdbRatingResponse(rating = 8.7)
        tmdbApi.seasonEpisodes[2] = listOf(1, 2)
        ratingsDao.putEpisodeRatings(
            listOf(EpisodeRatingEntity(SHOW_ID, 2, 1, "tt0000011", rating = 8.9, fetchedAt = NOW)),
        )

        val ratings = repository().episodeRatings(
            SHOW_ID,
            2,
            mediaId = 259_909L,
            expectedEpisodeCount = 2,
        )

        assertThat(ratings[1]?.value).isEqualTo(8.9)
        assertThat(ratings[2]?.value).isEqualTo(8.7)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
        // The spine check failed locally, and the store is the only authority: TMDB is not asked.
        assertThat(tmdbApi.seasonCalls).isEqualTo(0)
    }

    @Test
    fun `a fully stored show asks TMDB about no season at all`() = runTest {
        // Five seasons, every episode stored and fresh: nothing is missing, so the network has no
        // question to answer. Asking TMDB «is the cache complete?» made every open N requests.
        (1..5).forEach { season ->
            ratingsDao.putEpisodeRatings(
                (1..3).map { episode ->
                    EpisodeRatingEntity(
                        SHOW_ID,
                        season,
                        episode,
                        "tt0000$season$episode",
                        rating = 8.0,
                        fetchedAt = NOW,
                    )
                },
            )
        }

        val repository = repository()
        (1..5).forEach { season ->
            repository.episodeRatings(SHOW_ID, season, mediaId = 259_909L, expectedEpisodeCount = 3)
        }

        assertThat(tmdbApi.seasonCalls).isEqualTo(0)
        assertThat(dbApi.seasonCalls).isEqualTo(0)
        // Seeding wrote the rows; opening them changed nothing, so nothing was written again.
        assertThat(ratingsDao.putEpisodeCalls).isEqualTo(5)
    }

    @Test
    fun `a stored row whose only change is its episode id is written again`() = runTest {
        // The id is the key every source understands; treating it as «unchanged» would leave the
        // season permanently blank.
        ratingsDao.putEpisodeRatings(
            listOf(EpisodeRatingEntity(SHOW_ID, 1, 1, "tt0000011", rating = 8.9, fetchedAt = 0L)),
        )
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(dbEpisode(episode = 1, id = "tt0000021", rating = null)),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1)

        assertThat(ratings[1]?.value).isEqualTo(8.9)
        val stored = ratingsDao.episodeRatings(SHOW_ID, 1).single()
        assertThat(stored.imdbId).isEqualTo("tt0000021")
        assertThat(stored.rating).isEqualTo(8.9)
    }

    @Test
    fun `a stored season that covers less than the spine still asks the store`() = runTest {
        // The local check is an optimisation, never an assumption: two rows against a spine of
        // three means the newest episode was never asked about, so the store runs.
        seasonNumberingDao.upsertNumbers(
            (1..3).map {
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(259_909L, "tv", 1, it)
            },
        )
        ratingsDao.putEpisodeRatings(
            (1..2).map { episode ->
                EpisodeRatingEntity(SHOW_ID, 1, episode, "tt000001$episode", rating = 8.0, fetchedAt = NOW)
            },
        )
        tmdbApi.seasonEpisodes[1] = listOf(1, 2, 3)
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(
                dbEpisode(episode = 1, id = "tt0000011", rating = 8.0),
                dbEpisode(episode = 2, id = "tt0000012", rating = 8.0),
                dbEpisode(episode = 3, id = "tt0000013", rating = 9.1),
            ),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1, mediaId = 259_909L, expectedEpisodeCount = 3)

        // The spine check could not vouch for the season, and the store answered the episode the
        // rows were missing. TMDB is never asked to confirm a numbering it does not own.
        assertThat(tmdbApi.seasonCalls).isEqualTo(0)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
        assertThat(ratings[3]?.value).isEqualTo(9.1)
    }

    @Test
    fun `a stored season whose numbering is not contiguous asks the store`() = runTest {
        // The spine holds three numbers, the stored rows only two: the local check cannot vouch
        // for the season, so the store is asked instead of the rows being trusted.
        seasonNumberingDao.upsertNumbers(
            (1..3).map {
                com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity(259_909L, "tv", 1, it)
            },
        )
        ratingsDao.putEpisodeRatings(
            (1..2).map { episode ->
                EpisodeRatingEntity(SHOW_ID, 1, episode, "tt000001$episode", rating = 8.0, fetchedAt = NOW)
            },
        )
        tmdbApi.seasonEpisodes[1] = listOf(1, 2, 3)
        dbApi.fail = false
        dbApi.seasons["$SHOW_ID/1"] = dbSeason(
            episodes = listOf(dbEpisode(episode = 3, id = "tt0000013", rating = 9.1)),
        )

        val ratings = repository().episodeRatings(SHOW_ID, 1, mediaId = 259_909L, expectedEpisodeCount = 3)

        assertThat(tmdbApi.seasonCalls).isEqualTo(0)
        assertThat(dbApi.seasonCalls).isEqualTo(1)
        assertThat(ratings[3]?.value).isEqualTo(9.1)
    }

    /** A stats-store season as `/api/db/v1/season/{series}/{season}` returns it. */
    private fun dbSeason(
        season: Int = 1,
        ttl: Long? = null,
        episodes: List<DbEpisodeItem>,
    ) = DbSeasonResponse(series = SHOW_ID, season = season, ttl = ttl, episodes = episodes)

    /** A season episode; `rating == null` reproduces the store's `stats.imdb == null`. */
    private fun dbEpisode(
        episode: Int,
        id: String? = null,
        rating: Double? = null,
        votes: Int? = null,
        ttl: Long? = null,
    ) = DbEpisodeItem(
        episode = episode,
        id = id,
        stats = DbStats(imdb = rating?.let { DbImdbStats(rating = it, votes = votes) }),
        ttl = ttl,
    )

    private companion object {
        const val SHOW_ID = "tt0903747"
    }
}

// File-private test doubles. They live at file scope so the test class stays under detekt's
// LargeClass limit; behaviour is unchanged.
private const val STUB_VERSION = 1_000L
private const val MOVIE = "movie"
private const val NOW = 10_000_000L

private data class BrowseUpdate(val rating: Double?, val votes: Int?, val source: String?)

private fun libraryEntry(mediaId: Long) = LibraryEntry(
    mediaId = mediaId,
    mediaType = MOVIE,
    title = "Title $mediaId",
    posterPath = null,
    backdropPath = null,
    userRating = null,
    review = null,
    isLiked = false,
    isInWatchlist = false,
    isWatched = false,
    watchedAt = null,
    updatedAt = NOW,
)

private fun summary(mediaId: Long = 1L, imdbRating: Double? = null) = MediaSummary(
    mediaId = mediaId,
    mediaType = MOVIE,
    title = "The Shawshank Redemption",
    originalTitle = null,
    posterPath = null,
    backdropPath = null,
    overview = null,
    releaseDate = "1994-09-23",
    imdbRating = imdbRating,
)

/** A stats-store item as `/api/db/v1` returns it, for stubbing [StubDbApi.ratings]. */
private fun dbItem(
    id: String,
    rating: Double,
    votes: Int? = null,
    ttl: Long? = null,
    provisional: Boolean? = null,
) = DbTitleItem(
    id = id,
    stats = DbStats(imdb = DbImdbStats(rating = rating, votes = votes, provisional = provisional)),
    ttl = ttl,
    provisional = provisional,
)

private class FakeRatingsDao : RatingsDao {

    val browseUpdates = mutableListOf<BrowseUpdate>()
    private val browseRows = mutableListOf<BrowseItemEntity>()
    private val ratings = mutableMapOf<String, ImdbRatingEntity>()
    private val externalIds = mutableMapOf<String, ExternalIdEntity>()
    private val episodeCache = mutableMapOf<Triple<String, Int, Int>, EpisodeRatingEntity>()

    /** Transaction-safety probe: true while a [TransactionRunner] block is running. */
    var inTransaction: () -> Boolean = { false }

    /** (DAO method, inTransaction) recorded at every write, for the transaction-safety tests. */
    val writeStates = mutableListOf<Pair<String, Boolean>>()

    /** Pre-populates the cache, as an earlier app version or the folder would have. */
    fun seed(entity: ImdbRatingEntity) {
        ratings[entity.imdbId] = entity
    }

    /** Pre-populates the local TMDB→IMDb bridge, as a resolved browse page would have. */
    fun seedExternalId(entity: ExternalIdEntity) {
        externalIds["${entity.mediaType}-${entity.mediaId}"] = entity
    }

    override suspend fun ratingOf(imdbId: String): ImdbRatingEntity? = ratings[imdbId]

    override suspend fun ratingsOf(imdbIds: List<String>): List<ImdbRatingEntity> =
        imdbIds.mapNotNull { ratings[it] }

    override suspend fun putRatings(entities: List<ImdbRatingEntity>) {
        entities.forEach { ratings[it.imdbId] = it }
    }

    override suspend fun externalIdOf(mediaId: Long, mediaType: String): ExternalIdEntity? =
        externalIds["$mediaType-$mediaId"]

    /** عد4: the count of bridge reads, so the person page's N+1 stays out. */
    var externalIdReads = 0

    override suspend fun externalIdsOf(mediaIds: List<Long>): List<ExternalIdEntity> {
        externalIdReads++
        return externalIds.values.filter { it.mediaId in mediaIds }
    }

    override suspend fun putExternalId(entity: ExternalIdEntity) {
        writeStates += "putExternalId" to inTransaction()
        externalIds["${entity.mediaType}-${entity.mediaId}"] = entity
    }

    override suspend fun episodeRatings(showImdbId: String, season: Int): List<EpisodeRatingEntity> =
        episodeCache.values.filter { it.showImdbId == showImdbId && it.season == season }

    /** Every write of a season's rows, so a «nothing changed» open can be proven write-free. */
    var putEpisodeCalls = 0

    override suspend fun putEpisodeRatings(entities: List<EpisodeRatingEntity>) {
        putEpisodeCalls++
        entities.forEach { episodeCache[Triple(it.showImdbId, it.season, it.episode)] = it }
    }

    override suspend fun updateBrowseRating(
        label: String,
        mediaId: Long,
        mediaType: String,
        rating: Double?,
        votes: Int?,
        source: String?,
    ) {
        browseUpdates += BrowseUpdate(rating, votes, source)
        browseRows.replaceAll { row ->
            if (row.label == label && row.mediaId == mediaId && row.mediaType == mediaType) {
                row.copy(imdbRating = rating, imdbVotes = votes, ratingSource = source)
            } else {
                row
            }
        }
    }

    override suspend fun browseItems(label: String): List<BrowseItemEntity> =
        browseRows.filter { it.label == label }.sortedBy { it.orderIndex }

    override suspend fun updateBrowseOrder(
        label: String,
        mediaId: Long,
        mediaType: String,
        orderIndex: Int,
    ) {
        browseRows.replaceAll { row ->
            if (row.label == label && row.mediaId == mediaId && row.mediaType == mediaType) {
                row.copy(orderIndex = orderIndex)
            } else {
                row
            }
        }
    }

    override suspend fun updateUserMediaRating(
        mediaId: Long,
        mediaType: String,
        rating: Double?,
        source: String?,
    ) {
        writeStates += "updateUserMediaRating" to inTransaction()
    }
}

private class StubShardApi : ImdbShardApi {
    val shards = mutableMapOf<String, Map<String, List<Double>>>()
    var version = RatingsVersionResponse(updated = STUB_VERSION)
    var versionCalls = 0
    var shardCalls = 0
    var versionError = false

    override suspend fun shard(shard: String): Map<String, List<Double>> {
        shardCalls++
        return shards[shard] ?: error("shard $shard not stubbed")
    }

    override suspend fun version(): RatingsVersionResponse {
        versionCalls++
        if (versionError) error("version down")
        return version
    }
}

private class StubCinemetaApi : CinemetaApi {
    var imdbRating: String? = null
    var videos: List<CinemetaVideoDto> = emptyList()
    var calls = 0
    var error = false

    override suspend fun meta(type: String, imdbId: String): CinemetaResponse {
        calls++
        if (error) error("cinemeta down")
        return CinemetaResponse(meta = CinemetaMeta(imdbRating = imdbRating, videos = videos))
    }
}

private class RatingsStubImdbRatingApi : ImdbRatingApi {
    val ratings = mutableMapOf<String, ImdbRatingResponse>()
    var calls = 0

    override suspend fun rating(imdbId: String): ImdbRatingResponse {
        calls++
        return ratings[imdbId] ?: error("rating for $imdbId not stubbed")
    }
}

/**
 * The stats store. It fails by default so every pre-existing test keeps exercising the legacy
 * chain; a test opts in per id via [ratings] after setting [fail] to `false`.
 */
private class StubDbApi : DbApi {
    var fail = true
    val ratings = mutableMapOf<String, DbTitleItem>()
    val seasons = mutableMapOf<String, DbSeasonResponse>()
    val batches = mutableListOf<List<String>>()
    var titlesCalls = 0
    var titleCalls = 0
    var seasonCalls = 0

    override suspend fun titles(ids: String): DbTitlesResponse {
        titlesCalls++
        val requested = ids.split(",").filter { it.isNotBlank() }
        batches += requested
        if (fail) error("stats store down")
        val results = requested.mapNotNull { ratings[it] }
        return DbTitlesResponse(count = results.size, results = results)
    }

    override suspend fun title(id: String, kind: String?, aired: String?): DbTitleItem {
        titleCalls++
        if (fail) error("stats store down")
        return ratings[id]
            ?: DbTitleItem(id = id, stats = DbStats(imdb = null), reason = "unavailable")
    }

    override suspend fun season(series: String, season: Int): DbSeasonResponse {
        seasonCalls++
        if (fail) error("stats store down")
        return seasons["$series/$season"]
            ?: DbSeasonResponse(series = series, season = season, episodes = emptyList())
    }

    override suspend fun top(by: String, limit: Int, min: Int): DbTopResponse = error("not stubbed")
}

/** A [Clock] whose time the test can advance to exercise TTLs. */
private class MutableClock(var millis: Long) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = Instant.ofEpochMilli(millis)
}

private class RatingsStubTmdbApi : TmdbApi {

    override suspend fun reviews(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbReviewsDto = TmdbReviewsDto()
    var imdbId: String? = null
    var imdbIdsById = mutableMapOf<Long, String?>()
    var externalIdsCalls = 0

    override suspend fun externalIds(kind: String, id: Long): TmdbExternalIdsDto {
        externalIdsCalls++
        return TmdbExternalIdsDto(imdbId = imdbIdsById[id] ?: imdbId)
    }

    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ): TmdbDetailsResponse = error("details not stubbed")

    override suspend fun titleArt(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
    ): TmdbDetailsResponse = TmdbDetailsResponse(id = id)

    /** Episodes TMDB lists for a season, by season number. Empty = the bridge has nothing to add. */
    var seasonEpisodes = mutableMapOf<Int, List<Int>>()

    /**
     * How often a whole season was asked for. The hot path must never reach TMDB: a stored,
     * complete season is answered from Room alone (عد1).
     */
    var seasonCalls = 0

    /** The IMDb id TMDB is pretended to answer for an episode, by episode number. */
    var episodeIds = mutableMapOf<Int, String?>()
    var episodeIdCalls = 0

    override suspend fun season(id: Long, season: Int, language: String): TmdbSeasonResponse {
        seasonCalls++
        return TmdbSeasonResponse(
            seasonNumber = season,
            episodes = seasonEpisodes[season].orEmpty().map { number ->
                TmdbEpisodeDto(id = number.toLong(), episodeNumber = number)
            },
        )
    }

    override suspend fun episodeExternalIds(
        id: Long,
        season: Int,
        episode: Int,
    ): TmdbExternalIdsDto {
        episodeIdCalls++
        return TmdbExternalIdsDto(imdbId = episodeIds[episode])
    }

    override suspend fun titleWatchProviders(
        kind: String,
        id: Long,
    ): TmdbTitleWatchProvidersResponse = error("providers not stubbed")

    override suspend fun show(
        id: Long,
        language: String,
        appendToResponse: String,
    ): TmdbShowResponse = error("not stubbed")

    override suspend fun recommendations(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbPagedResponse = error("not stubbed")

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
    ): TmdbPagedResponse = error("not stubbed")

    override suspend fun nowPlayingMovies(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun upcomingMovies(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun airingTodaySeries(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun onTheAirSeries(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse()

    override suspend fun trendingMovies(language: String, page: Int): TmdbPagedResponse =
        error("not stubbed")

    override suspend fun trendingSeries(language: String, page: Int): TmdbPagedResponse =
        error("not stubbed")

    override suspend fun genres(kind: String, language: String): TmdbGenreListResponse =
        error("not stubbed")

    override suspend fun watchProviders(
        kind: String,
        language: String,
        watchRegion: String,
    ): TmdbWatchProvidersResponse = error("not stubbed")

    override suspend fun searchMulti(
        query: String,
        language: String,
        page: Int,
        includeAdult: Boolean,
    ): TmdbPagedResponse = error("not stubbed")

    override suspend fun person(
        personId: Long,
        language: String,
        appendToResponse: String,
    ): TmdbPersonResponse = error("not stubbed")
    override suspend fun movieImages(
        id: Long,
        languages: String
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
        com.alfifi.tvtracker.core.network.model.TmdbImagesDto()

    override suspend fun tvImages(
        id: Long,
        languages: String,
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto =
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
