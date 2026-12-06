package com.alfifi.tvtracker.core.data.repository

import androidx.paging.PagingSource
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * The feeder's own contract: one page per click, stored under the definition's label, asking TMDB
 * for the page after the last one it stored.
 */
class SmartListCatalogSourceTest {

    private val browse = RecordingBrowseDao()
    private val api = RecordingTmdbApi()
    private val source = SmartListCatalogSource(
        tmdbApi = api.proxy,
        browseDao = browse,
        ratingsRepository = unusedRatings(),
        transactionRunner = { block -> block() },
        clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC),
    )

    @Test
    fun `a movie list stores one page of candidates under its own label`() = runTest {
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(yearFrom = 2010, yearTo = 2020),
        )

        val result = source.fetchPage(definition)

        assertThat(result).isEqualTo(SmartListCatalogResult.Stored(added = 2, endReached = false))
        val label = SmartListCatalogRules.labelFor(definition)
        assertThat(browse.items.map { it.label }.toSet()).containsExactly(label)
        // Page one, recorded as the order index so the next fetch knows where to continue.
        assertThat(browse.items.map { it.orderIndex }.toSet()).containsExactly(1)
        assertThat(browse.items.map { it.mediaType }.toSet()).containsExactly("movie")
        assertThat(browse.items.map { it.fetchedAt }.toSet()).containsExactly(NOW)
        // The advertised year range became a floor; the ceiling stays with the query.
        assertThat(api.calls.single().releaseDateGte).isEqualTo("2010-01-01")
        assertThat(api.calls.single().releaseYear).isNull()
    }

    @Test
    fun `the next page is the one after the stored one`() = runTest {
        val definition = SmartListDefinition(scope = SmartListScope.SERIES)

        source.fetchPage(definition)
        source.fetchPage(definition)

        assertThat(api.calls.map { it.page }).containsExactly(1, 2).inOrder()
        assertThat(browse.items.map { it.orderIndex }.toSet()).containsExactly(1, 2)
    }

    @Test
    fun `a works list fetches both kinds into the same definition`() = runTest {
        source.fetchPage(SmartListDefinition(scope = SmartListScope.WORKS))

        assertThat(api.calls.map { it.kind }).containsExactly("movie", "tv").inOrder()
    }

    @Test
    fun `an unfetchable definition never touches the network`() = runTest {
        val episodes = SmartListDefinition(scope = SmartListScope.EPISODES)
        val mine = SmartListDefinition(
            conditions = SmartListConditions(minMyRating = 8.0),
        )

        assertThat(source.fetchPage(episodes)).isEqualTo(SmartListCatalogResult.Unsupported)
        assertThat(source.fetchPage(mine)).isEqualTo(SmartListCatalogResult.Unsupported)
        // A window or a note lives on a row a fetch never creates; nothing is asked of TMDB.
        assertThat(
            source.fetchPage(
                SmartListDefinition(conditions = SmartListConditions(watchedWithinDays = 7)),
            ),
        ).isEqualTo(SmartListCatalogResult.Unsupported)
        assertThat(
            source.fetchPage(SmartListDefinition(conditions = SmartListConditions(reviewedOnly = true))),
        ).isEqualTo(SmartListCatalogResult.Unsupported)
        assertThat(api.calls).isEmpty()
        assertThat(browse.items).isEmpty()
    }

    @Test
    fun `an empty answer ends the definition instead of storing nothing silently`() = runTest {
        api.page = 1
        api.totalPages = 1
        api.results = emptyList()

        val result = source.fetchPage(SmartListDefinition(scope = SmartListScope.MOVIES))

        assertThat(result).isEqualTo(SmartListCatalogResult.Stored(added = 0, endReached = true))
        assertThat(browse.items).isEmpty()
    }

    @Test
    fun `a list ordered by year stores its page under that order and asks for it`() = runTest {
        val definition = SmartListDefinition(scope = SmartListScope.MOVIES)

        source.fetchPage(definition, SmartListSort.YEAR)

        assertThat(api.calls.single().sortBy).isEqualTo("primary_release_date.desc")
        assertThat(browse.items.map { it.label }.toSet())
            .containsExactly(SmartListCatalogRules.labelFor(definition, SmartListSort.YEAR))
        // The same definition in another order is a different page, under a different label.
        assertThat(SmartListCatalogRules.labelFor(definition, SmartListSort.YEAR))
            .isNotEqualTo(SmartListCatalogRules.labelFor(definition, SmartListSort.RELEVANCE))
    }

    @Test
    fun `relevance asks for the vote floor that keeps a top-rated page honest`() = runTest {
        source.fetchPage(SmartListDefinition(scope = SmartListScope.SERIES))

        assertThat(api.calls.single().sortBy).isEqualTo("vote_average.desc")
        assertThat(api.calls.single().voteCountGte)
            .isEqualTo(SmartListCatalogRules.MIN_RELEVANCE_VOTES)
    }

    /** A failure must leave the rows the device already holds untouched and say so. */
    @Test
    fun `a network failure is reported, not thrown`() = runTest {
        // The proxy answers 5xx as an `HttpException`, exactly as Retrofit does for a failed request.
        api.failure = HttpException(
            retrofit2.Response.error<Any>(503, "".toResponseBody("text/plain".toMediaType())),
        )

        val result = source.fetchPage(SmartListDefinition(scope = SmartListScope.MOVIES))

        assertThat(result).isEqualTo(SmartListCatalogResult.Failed)
        assertThat(browse.items).isEmpty()
    }

    private class RecordingBrowseDao : BrowseDao {
        val items = mutableListOf<BrowseItemEntity>()

        override fun pagingSource(label: String): PagingSource<Int, BrowseItemEntity> =
            error("not used by the feeder")

        override fun observeCount(label: String): Flow<Int> = flowOf(0)

        override suspend fun count(label: String): Int = items.count { it.label == label }

        override suspend fun insertAll(items: List<BrowseItemEntity>) {
            this.items += items
        }

        override suspend fun clear(label: String) = Unit

        override suspend fun maxOrderIndex(label: String): Int? =
            items.filter { it.label == label }.maxOfOrNull { it.orderIndex }

        override suspend fun deleteStaleSmartRows(cutoff: Long) {
            items.removeAll { it.label.startsWith("smart|") && it.fetchedAt < cutoff }
        }

        override suspend fun deleteFrom(label: String, fromIndex: Int) = Unit
    }

    /** Records every `discover` call and answers with one configurable page. */
    private class RecordingTmdbApi {
        data class Call(
            val kind: String,
            val page: Int,
            val sortBy: String,
            val voteCountGte: Int?,
            val releaseYear: Int?,
            val airYear: Int?,
            val releaseDateGte: String?,
            val firstAirDateGte: String?,
        )

        val calls = mutableListOf<Call>()
        var page = 1
        var totalPages: Int? = 2
        var results: List<TmdbMediaDto> = listOf(
            TmdbMediaDto(id = 603, title = "فيلم", releaseDate = "2011-01-01", genreIds = emptyList()),
            TmdbMediaDto(id = 604, title = "فيلم آخر", releaseDate = "2012-01-01", genreIds = emptyList()),
        )
        var failure: Exception? = null

        val proxy: TmdbApi = Proxy.newProxyInstance(
            TmdbApi::class.java.classLoader,
            arrayOf(TmdbApi::class.java),
        ) { _, method, args ->
            when (method.name) {
                "discover" -> {
                    failure?.let { throw it }
                    calls += Call(
                        kind = args[0] as String,
                        page = args[2] as Int,
                        sortBy = args[3] as String,
                        voteCountGte = args[13] as Int?,
                        // The interface's own parameter order: kind, language, page, sortBy, then
                        // the four genre/provider slots, then the date filters and the vote floor.
                        releaseYear = args[9] as Int?,
                        airYear = args[10] as Int?,
                        releaseDateGte = args[11] as String?,
                        firstAirDateGte = args[12] as String?,
                    )
                    TmdbPagedResponse(page = page, results = results, totalPages = totalPages)
                }

                "equals" -> false
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "RecordingTmdbApi"
                else -> error("unexpected TMDB call ${method.name}")
            }
        } as TmdbApi
    }

    private companion object {
        const val NOW = 1_700_000_000_000L

        /** The feeder must not enrich unless an IMDb rule asks; any call is a test failure. */
        fun unusedRatings(): RatingsRepository = Proxy.newProxyInstance(
            RatingsRepository::class.java.classLoader,
            arrayOf(RatingsRepository::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "equals" -> false
                "hashCode" -> System.identityHashCode(method)
                "toString" -> "unusedRatings"
                else -> error("ratings were resolved without an IMDb rule: ${method.name}")
            }
        } as RatingsRepository
    }
}
