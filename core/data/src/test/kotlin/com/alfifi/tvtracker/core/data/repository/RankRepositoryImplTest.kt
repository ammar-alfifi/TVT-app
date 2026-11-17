package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.model.DbEpisodeItem
import com.alfifi.tvtracker.core.network.model.DbSeasonResponse
import com.alfifi.tvtracker.core.network.model.DbTitleItem
import com.alfifi.tvtracker.core.network.model.DbTitlesResponse
import com.alfifi.tvtracker.core.network.model.DbTopItem
import com.alfifi.tvtracker.core.network.model.DbTopResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

class RankRepositoryImplTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val dao = RankApiCacheDaoStub()
    private val apiCache = ApiCacheStore(dao)
    private val seed = RankSeedSourceStub()
    private val dbApi = RankDbApiStub()
    private val repository = RankRepositoryImpl(
        dbApi = dbApi,
        apiCache = apiCache,
        seedSource = seed,
        json = json,
    )

    @Test
    fun `the seed orders the first run when nothing is cached`() = runTest {
        seed.raw = seedJson()

        val ranking = repository.ranking(RankBy.VOTES, minImdbVotes = 50)

        assertThat(ranking.map { it.imdbId }).containsExactly("tt0000101", "tt0000102").inOrder()
        assertThat(ranking.map { it.rank }).containsExactly(1, 2).inOrder()
        assertThat(ranking.first().votes).isEqualTo(900)
    }

    @Test
    fun `the cached top answer is the first source over the seed`() = runTest {
        seed.raw = seedJson()
        repository.refresh(RankBy.VOTES, minImdbVotes = 50)

        // After a refresh, later runs must not fall back to the seed.
        seed.raw = seedJson(other = true)
        val ranking = repository.ranking(RankBy.VOTES, minImdbVotes = 50)

        assertThat(ranking.map { it.imdbId }).containsExactly("tt0000101", "tt0000102").inOrder()
    }

    @Test
    fun `refresh replaces the cached ordering in one atomic write`() = runTest {
        repository.refresh(RankBy.VOTES, minImdbVotes = 50)
        val writesAfterFirst = dao.putCount
        dbApi.answer = DbTopResponse(
            items = listOf(DbTopItem(id = "tt0000303", rank = 1, rating = 8.0, votes = 800)),
        )

        repository.refresh(RankBy.VOTES, minImdbVotes = 50)

        val ranking = repository.ranking(RankBy.VOTES, minImdbVotes = 50)
        // The old ordering is gone wholesale: one upsert replaced the previous payload.
        assertThat(ranking.map { it.imdbId }).containsExactly("tt0000303")
        assertThat(dao.putCount - writesAfterFirst).isEqualTo(1)
    }

    @Test
    fun `refresh nominates the query minimum server-side`() = runTest {
        repository.refresh(RankBy.RATING, minImdbVotes = 1_000)

        val request = dbApi.topRequests.single()
        assertThat(request.first).isEqualTo("rating")
        assertThat(request.second).isEqualTo(200)
        assertThat(request.third).isEqualTo(1_000)
    }

    @Test
    fun `a failed refresh keeps the seed ordering and reports failure`() = runTest {
        seed.raw = seedJson()
        dbApi.failure = IllegalStateException("store down")

        val refreshed = repository.refresh(RankBy.VOTES, minImdbVotes = 50)

        assertThat(refreshed).isNull()
        assertThat(repository.ranking(RankBy.VOTES, minImdbVotes = 50).map { it.imdbId })
            .containsExactly("tt0000101", "tt0000102").inOrder()
    }

    @Test
    fun `an unavailable ranking simply yields no ordering`() = runTest {
        seed.raw = null

        assertThat(repository.ranking(RankBy.VOTES, minImdbVotes = 50)).isEmpty()
    }

    @Test
    fun `seed rows without an id or rank are dropped`() = runTest {
        seed.raw =
            """{"items":[{"imdbId":"tt0000101","rank":1},{"imdbId":"","rank":2},{"imdbId":"tt0000103"}]}"""

        val ranking = repository.ranking(RankBy.VOTES, minImdbVotes = 50)

        assertThat(ranking.map { it.imdbId }).containsExactly("tt0000101")
    }

    @Test
    fun `the two rankings are cached apart`() = runTest {
        dbApi.answer = DbTopResponse(items = listOf(DbTopItem(id = "tt0000101", rank = 1)))
        repository.refresh(RankBy.VOTES, minImdbVotes = 50)
        dbApi.answer = DbTopResponse(items = listOf(DbTopItem(id = "tt0000102", rank = 1)))
        repository.refresh(RankBy.RATING, minImdbVotes = 50)

        assertThat(repository.ranking(RankBy.VOTES, 50).map { it.imdbId })
            .containsExactly("tt0000101")
        assertThat(repository.ranking(RankBy.RATING, 50).map { it.imdbId })
            .containsExactly("tt0000102")
    }

    @Test
    fun `the rating ranking is the IMDb chart order, not a re-sort of the seed`() = runTest {
        // The seed ranks «One» first; IMDb's chart puts «Chart One» there. The chart must win, and
        // the row keeps the chart's own rank and TMDB bridge.
        seed.raw = seedJson()
        seed.topRaw = topJson()

        val works = repository.works(RankBy.RATING, MediaKind.MOVIE, limit = 2)

        assertThat(works.map { it.imdbId }).containsExactly("tt0000201", "tt0000202").inOrder()
        assertThat(works.map { it.rank }).containsExactly(1, 2).inOrder()
        assertThat(works.first().tmdbId).isEqualTo(201)
    }

    @Test
    fun `the chart only serves its own kind`() = runTest {
        seed.raw = seedJson()
        seed.topRaw = topJson()

        val series = repository.works(RankBy.RATING, MediaKind.SERIES, limit = 5)

        assertThat(series.map { it.imdbId }).containsExactly("tt0000203")
    }

    @Test
    fun `the vote ranking still comes from the seed, not the chart`() = runTest {
        seed.raw = seedJson()
        seed.topRaw = topJson()

        val works = repository.works(RankBy.VOTES, MediaKind.MOVIE, limit = 5)

        assertThat(works.map { it.imdbId }).containsExactly("tt0000101")
    }

    @Test
    fun `a missing chart falls back to the seed's rating order`() = runTest {
        seed.raw = seedJson()
        seed.topRaw = null

        val works = repository.works(RankBy.RATING, MediaKind.MOVIE, limit = 5)

        assertThat(works.map { it.imdbId }).containsExactly("tt0000101")
    }

    @Test
    fun `repeated vote pages parse the bundled seed only once`() = runTest {
        seed.raw = seedJson()

        val first = repository.works(RankBy.VOTES, MediaKind.MOVIE, limit = 1)
        val second = repository.works(RankBy.VOTES, MediaKind.MOVIE, limit = 1)

        assertThat(first.map { it.imdbId }).containsExactly("tt0000101")
        assertThat(second.map { it.imdbId }).containsExactly("tt0000101")
        assertThat(seed.readCount).isEqualTo(1)
    }

    private fun topJson(): String = """{"asOf":"2026-11-11","lists":{""" +
        """"movies":[""" +
        """{"rank":1,"imdbId":"tt0000201","tmdbId":201,"kind":"movie","title":"Chart One",""" +
        """"rating":9.0,"votes":1000},""" +
        """{"rank":2,"imdbId":"tt0000202","tmdbId":202,"kind":"movie","title":"Chart Two",""" +
        """"rating":8.9,"votes":900}],""" +
        """"tv":[{"rank":1,"imdbId":"tt0000203","tmdbId":203,"kind":"tv","title":"Chart Show",""" +
        """"rating":9.2,"votes":800}]}}"""

    private fun seedJson(other: Boolean = false): String = if (other) {
        """{"items":[{"imdbId":"tt0000999","rank":1}]}"""
    } else {
        """{"by":"votes","asOf":"2026-10-16","count":2,"items":[""" +
            """{"imdbId":"tt0000102","tmdbId":2,"kind":"tv","title":"Two","votes":400,"rank":2},""" +
            """{"imdbId":"tt0000101","tmdbId":1,"kind":"movie","title":"One","votes":900,"rank":1}]}"""
    }
}

private class RankSeedSourceStub : RankSeedSource {

    var raw: String? = null
    var topRaw: String? = null
    var readCount: Int = 0

    override fun read(): String? {
        readCount += 1
        return raw
    }

    override fun readTop(): String? = topRaw
}

private class RankApiCacheDaoStub : ApiCacheDao {

    private val rows = mutableMapOf<String, ApiCacheEntity>()
    var putCount = 0

    override suspend fun get(cacheKey: String): ApiCacheEntity? = rows[cacheKey]

    override fun observe(cacheKey: String): Flow<ApiCacheEntity?> = flowOf(rows[cacheKey])

    override suspend fun put(entity: ApiCacheEntity) {
        putCount += 1
        rows[entity.cacheKey] = entity
    }

    override suspend fun purgeExpired(now: Long): Int = 0

    override suspend fun clear() = rows.clear()
}

private class RankDbApiStub : DbApi {

    /** `(by, limit, min)` of every `/top` call. */
    val topRequests = mutableListOf<Triple<String, Int, Int>>()
    var failure: Throwable? = null
    var answer = DbTopResponse(
        by = "votes",
        limit = 200,
        min = 50,
        count = 2,
        items = listOf(
            DbTopItem(id = "tt0000101", rank = 1, rating = 8.8, votes = 900),
            DbTopItem(id = "tt0000102", rank = 2, rating = 7.1, votes = 400),
        ),
    )

    override suspend fun titles(ids: String): DbTitlesResponse = DbTitlesResponse()

    override suspend fun title(id: String, kind: String?, aired: String?): DbTitleItem = DbTitleItem()

    override suspend fun season(series: String, season: Int): DbSeasonResponse = DbSeasonResponse(
        episodes = emptyList<DbEpisodeItem>(),
    )

    override suspend fun top(by: String, limit: Int, min: Int): DbTopResponse {
        topRequests += Triple(by, limit, min)
        failure?.let { throw it }
        return answer
    }
}
