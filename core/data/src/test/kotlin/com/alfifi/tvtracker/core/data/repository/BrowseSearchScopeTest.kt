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
 * The category seam: the default search drops anime series (people stay), while anime films are
 * ordinary animation movies and stay visible; the Anime category's own search keeps only Japanese
 * animation series (films and people dropped).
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

    /** Chinese animation: never anime. */
    private val chineseSeries = TmdbMediaDto(
        id = 888,
        name = "Chinese Animation",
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
    fun `default search drops anime series but keeps anime films people and live action`() = runTest {
        val results = repository().search("One Piece")

        // The anime film is ordinary animation (a movie), so it stays; only the anime series is
        // isolated. The western/CN/zh series and the person stay too.
        assertThat(results.filterIsInstance<SearchResult.Media>().map { it.summary.mediaId })
            .containsExactly(900667L, 111110L, 777L, 888L).inOrder()
        assertThat(results.filterIsInstance<SearchResult.Person>().map { it.summary.id })
            .containsExactly(308385L)
    }

    @Test
    fun `anime search keeps only anime series`() = runTest {
        val results = repository().searchAnime("One Piece")

        // The Japanese animation film is not anime: only the series survives.
        assertThat(results.filterIsInstance<SearchResult.Media>().map { it.summary.mediaId })
            .containsExactly(241709L)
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
                    chineseSeries,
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
