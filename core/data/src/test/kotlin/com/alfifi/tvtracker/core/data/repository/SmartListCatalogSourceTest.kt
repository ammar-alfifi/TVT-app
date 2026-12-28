package com.alfifi.tvtracker.core.data.repository

import androidx.paging.PagingSource
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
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
    private val ratings = RecordingRatings()
    private val source = SmartListCatalogSource(
        tmdbApi = api.proxy,
        browseDao = browse,
        ratingsRepository = ratings.repository,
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
    fun `an anime-only list asks origin and language sides and stores each work once`() =
        runTest {
            val definition = SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(animeOnly = true),
            )

            val result = source.fetchPage(definition)

            assertThat(api.calls).hasSize(2)
            assertThat(api.calls.map { it.withGenres }).containsExactly("16", "16")
            assertThat(api.calls.map { it.withOriginCountry to it.withOriginalLanguage })
                .containsExactly("JP" to null, null to "ja")
            // The fake answers the same two works to both calls; identity dedupe keeps one pair.
            assertThat(result).isEqualTo(SmartListCatalogResult.Stored(added = 2, endReached = false))
            assertThat(browse.items).hasSize(2)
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
            source.fetchPage(SmartListDefinition(conditions = SmartListConditions(reviewed = true))),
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
            val withGenres: String? = null,
            val withOriginalLanguage: String? = null,
            val withOriginCountry: String? = null,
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
                        withGenres = args[4] as String?,
                        withOriginalLanguage = args[14] as String?,
                        withOriginCountry = args[15] as String?,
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

    @Test
    fun `a relevance page resolves the scores it is ordered by`() = runTest {
        // The plan orders a relevance page by the public score; a row stored without one sinks
        // below every scored local work, so the fetched page would add rows offline never shows.
        source.fetchPage(SmartListDefinition(scope = SmartListScope.MOVIES), SmartListSort.RELEVANCE)

        assertThat(ratings.resolved).hasSize(2)
        // A name-ordered page needs no score for its order, so the slow chain is skipped.
        ratings.resolved = emptyList()
        source.fetchPage(SmartListDefinition(scope = SmartListScope.MOVIES), SmartListSort.NAME)
        assertThat(ratings.resolved).isEmpty()
    }

    @Test
    fun `a public-rating page resolves the scores it is ordered by`() = runTest {
        source.fetchPage(SmartListDefinition(scope = SmartListScope.MOVIES), SmartListSort.PUBLIC_RATING)

        assertThat(api.calls.single().sortBy).isEqualTo("vote_average.desc")
        assertThat(api.calls.single().voteCountGte)
            .isEqualTo(SmartListCatalogRules.MIN_RELEVANCE_VOTES)
        assertThat(ratings.resolved).hasSize(2)
    }

    @Test
    fun `an imdb rule resolves scores whatever the order is`() = runTest {
        source.fetchPage(
            SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(minImdbRating = 8.0),
            ),
            SmartListSort.NAME,
        )

        assertThat(ratings.resolved).hasSize(2)
    }

    @Test
    fun `an imdb rule never shares a store with the same fetch without it`() {
        val base = SmartListDefinition(scope = SmartListScope.MOVIES)
        val withScores = base.copy(conditions = SmartListConditions(minImdbRating = 8.0))

        // One stores the resolved IMDb score on its rows, the other stores none.
        assertThat(SmartListCatalogRules.labelFor(withScores))
            .isNotEqualTo(SmartListCatalogRules.labelFor(base))
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

/** Records every score a fetch asks for: the order and the rules decide whether it asks at all. */
private class RecordingRatings {

    var resolved: List<MediaSummary> = emptyList()

    val repository: RatingsRepository = Proxy.newProxyInstance(
        RatingsRepository::class.java.classLoader,
        arrayOf(RatingsRepository::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "resolveBrowse" -> {
                @Suppress("UNCHECKED_CAST")
                resolved = resolved + (args[0] as List<MediaSummary>)
                emptyMap<MediaRef, RatingValue?>()
            }

            "equals" -> proxy === args[0]
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "RecordingRatings"
            else -> error("unexpected ratings call ${method.name}")
        }
    } as RatingsRepository
}
