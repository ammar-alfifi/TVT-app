package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * ANIME_SUPPORT Card 5 at the repository seam: the default search drops effective anime
 * (people stay), and the Anime tab's own search keeps only anime media (people dropped).
 * A movie result carries no `origin_country` in search payloads — its `original_language`
 * still classifies it, which is exactly the JP/ja predicate's language branch.
 */
class BrowseSearchScopeTest {

    private val animeSeries = TmdbMediaDto(
        id = 241709,
        name = "ONE PIECE",
        mediaType = "tv",
        genreIds = listOf(16, 10759),
        originCountry = listOf("JP"),
        originalLanguage = "ja",
    )
    private val animeMovie = TmdbMediaDto(
        id = 900667,
        title = "ONE PIECE FILM RED",
        mediaType = "movie",
        genreIds = listOf(16, 12),
        originalLanguage = "ja",
    )
    private val liveAction = TmdbMediaDto(
        id = 111110,
        name = "ONE PIECE",
        mediaType = "tv",
        genreIds = listOf(10759, 10765),
        originCountry = listOf("US"),
        originalLanguage = "en",
    )

    /** A western cartoon: genre 16 but neither JP origin nor ja language — never anime. */
    private val westernCartoon = TmdbMediaDto(
        id = 777,
        name = "Western Cartoon",
        mediaType = "tv",
        genreIds = listOf(16),
        originCountry = listOf("US"),
        originalLanguage = "en",
    )

    /** Chinese animation: anime only while donghua is included. */
    private val donghuaSeries = TmdbMediaDto(
        id = 888,
        name = "Donghua",
        mediaType = "tv",
        genreIds = listOf(16),
        originCountry = listOf("CN"),
        originalLanguage = "zh",
    )
    private val person = TmdbMediaDto(
        id = 308385,
        name = "Eiichiro Oda",
        mediaType = "person",
    )

    @Test
    fun `default search drops anime media but keeps people and live action`() = runTest {
        val results = repository().search("One Piece")

        // The western cartoon and (donghua off) the CN/zh series are not effective anime,
        // so the default search keeps both; the people stay too.
        assertThat(results.filterIsInstance<SearchResult.Media>().map { it.summary.mediaId })
            .containsExactly(111110L, 777L, 888L).inOrder()
        assertThat(results.filterIsInstance<SearchResult.Person>().map { it.summary.id })
            .containsExactly(308385L)
    }

    @Test
    fun `anime search keeps only anime media`() = runTest {
        val results = repository().searchAnime("One Piece", includeDonghua = false)

        assertThat(results.filterIsInstance<SearchResult.Media>().map { it.summary.mediaId })
            .containsExactly(241709L, 900667L).inOrder()
        assertThat(results.filterIsInstance<SearchResult.Person>()).isEmpty()
    }

    @Test
    fun `anime search with donghua keeps chinese animation and still drops the western cartoon`() =
        runTest {
            val results = repository().searchAnime("One Piece", includeDonghua = true)

            assertThat(results.filterIsInstance<SearchResult.Media>().map { it.summary.mediaId })
                .containsExactly(241709L, 900667L, 888L).inOrder()
            assertThat(results.filterIsInstance<SearchResult.Person>()).isEmpty()
        }

    private fun repository(): BrowseRepositoryImpl = BrowseRepositoryImpl(
        tmdbApi = tmdbApi(),
        browseDao = unused(BrowseDao::class.java),
        remoteKeyDao = unused(RemoteKeyDao::class.java),
        ratingsDao = unused(RatingsDao::class.java),
        transactionRunner = TransactionRunner { block -> block() },
        apiCache = ApiCacheStore(unused(ApiCacheDao::class.java)),
        json = Json,
        ratingsRepository = FakeRatingsRepository(),
        rankRepository = unused(RankRepository::class.java),
        titleArt = TitleArtLocalizer(unused(TmdbApi::class.java)),
        clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
        appPreferences = object : com.alfifi.tvtracker.core.common.preference.AppPreferencesSource {
            override val preferences = kotlinx.coroutines.flow.flowOf(
                com.alfifi.tvtracker.core.common.preference.AppPreferences(),
            )
        },
    )

    private fun tmdbApi(): TmdbApi = Proxy.newProxyInstance(
        TmdbApi::class.java.classLoader,
        arrayOf(TmdbApi::class.java),
    ) { _, method, _ ->
        if (method.name == "searchMulti") {
            TmdbPagedResponse(
                results = listOf(
                    animeSeries,
                    animeMovie,
                    liveAction,
                    westernCartoon,
                    donghuaSeries,
                    person,
                ),
            )
        } else {
            error("Unexpected TMDB call: ${method.name}")
        }
    } as TmdbApi

    private fun <T> unused(type: Class<T>): T = Proxy.newProxyInstance(
        type.classLoader,
        arrayOf(type),
    ) { _, method, _ -> error("Unexpected ${method.name} call") } as T
}
