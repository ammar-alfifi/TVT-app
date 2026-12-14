package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbCombinedCredits
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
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
 * عد4: the person page ranks its credits by IMDb votes, and it used to ask the cache per credit —
 * `externalIdOf` then `ratingOf`, so 2×N statements for one page.
 *
 * The count is what matters, not the milliseconds: two `IN` reads answer any page size, and the
 * ranking order must not move (the same works, in the same order, as before the batch).
 */
class PersonDetailVotesTest {

    private val bridge = mutableMapOf<Pair<String, Long>, String>()
    private val ratings = mutableMapOf<String, Int>()

    private var externalIdReads = 0
    private var ratingReads = 0

    @Test
    fun `a sixty work page is answered by two reads, not two per work`() = runTest {
        val credits = (1L..60L).map { id -> media(id) }
        credits.forEachIndexed { index, credit ->
            bridge[credit.mediaType.orEmpty() to credit.id] = "tt$index"
            ratings["tt$index"] = index
        }

        val detail = repository(credits).personDetail(PERSON_ID)

        assertThat(detail.credits).hasSize(40)
        assertThat(externalIdReads).isAtMost(2)
        assertThat(ratingReads).isAtMost(2)
        // Highest vote count first, then newest — the order the per-credit loop produced.
        assertThat(detail.credits.first().mediaId).isEqualTo(60L)
        assertThat(detail.credits.last().mediaId).isEqualTo(21L)
    }

    @Test
    fun `a work with no cached bridge ranks below every work that has one`() = runTest {
        val credits = listOf(media(1), media(2))
        bridge["movie" to 1L] = "tt1"
        ratings["tt1"] = 5

        val detail = repository(credits).personDetail(PERSON_ID)

        assertThat(detail.credits.map { it.mediaId }).containsExactly(1L, 2L).inOrder()
    }

    private fun repository(credits: List<TmdbMediaDto>): BrowseRepositoryImpl = BrowseRepositoryImpl(
        tmdbApi = tmdbApi(credits),
        browseDao = unused(BrowseDao::class.java),
        remoteKeyDao = unused(RemoteKeyDao::class.java),
        ratingsDao = ratingsDao(),
        transactionRunner = TransactionRunner { block -> block() },
        apiCache = ApiCacheStore(unused(com.alfifi.tvtracker.core.database.dao.ApiCacheDao::class.java)),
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

    private fun tmdbApi(credits: List<TmdbMediaDto>): TmdbApi = Proxy.newProxyInstance(
        TmdbApi::class.java.classLoader,
        arrayOf(TmdbApi::class.java),
    ) { _, method, _ ->
        if (method.name == "person") {
            TmdbPersonResponse(
                id = PERSON_ID,
                name = "شخص",
                combinedCredits = TmdbCombinedCredits(cast = credits),
            )
        } else {
            error("Unexpected TMDB call: ${method.name}")
        }
    } as TmdbApi

    private fun ratingsDao(): RatingsDao = Proxy.newProxyInstance(
        RatingsDao::class.java.classLoader,
        arrayOf(RatingsDao::class.java),
    ) { _, method, args ->
        when (method.name) {
            "externalIdsOf" -> {
                externalIdReads++
                @Suppress("UNCHECKED_CAST")
                val ids = args?.first() as List<Long>
                ids.mapNotNull { mediaId ->
                    bridge.entries.firstOrNull { it.key.second == mediaId }?.let { entry ->
                        ExternalIdEntity(
                            mediaId = mediaId,
                            mediaType = entry.key.first,
                            imdbId = entry.value,
                            fetchedAt = 0,
                        )
                    }
                }
            }
            "ratingsOf" -> {
                ratingReads++
                @Suppress("UNCHECKED_CAST")
                val ids = args?.first() as List<String>
                ids.mapNotNull { imdbId ->
                    ratings[imdbId]?.let {
                        ImdbRatingEntity(
                            imdbId = imdbId,
                            rating = it.toDouble(),
                            votes = it,
                            source = "IMDB",
                            fetchedAt = 0,
                        )
                    }
                }
            }
            else -> error("Unexpected ratings call: ${method.name}")
        }
    } as RatingsDao

    private fun media(id: Long) = TmdbMediaDto(
        id = id,
        title = "عمل $id",
        mediaType = "movie",
        releaseDate = "2020-01-01",
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T> unused(type: Class<T>): T = Proxy.newProxyInstance(
        type.classLoader,
        arrayOf(type),
    ) { _, method, _ -> error("Unexpected ${type.simpleName} call: ${method.name}") } as T

    private companion object {
        const val PERSON_ID = 7L
    }
}
