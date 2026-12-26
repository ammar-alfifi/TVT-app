package com.alfifi.tvtracker.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.filter
import androidx.paging.map
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toPersonSummary
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.model.isAnime
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Three TMDB pages up front: the browse grid shows 7 columns at its widest, so 60 rows cover
 * several full screens before the first APPEND round-trip.
 */
private const val INITIAL_LOAD_SIZE = 60

/** One 7-column row plus one spare cell, so a fast scroll never reaches an unloaded item. */
private const val PREFETCH_DISTANCE = 8

internal fun browsePagingConfig(): PagingConfig = PagingConfig(
    pageSize = BrowsePaging.PAGE_SIZE,
    initialLoadSize = INITIAL_LOAD_SIZE,
    enablePlaceholders = false,
    prefetchDistance = PREFETCH_DISTANCE,
)

/**
 * Offline-first browse implementation: Room is the single source of truth for feeds (refilled by
 * [BrowseRemoteMediator]); slowly-changing metadata (genres, providers) is cached with a long TTL.
 */
@Singleton
class BrowseRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val remoteKeyDao: RemoteKeyDao,
    private val ratingsDao: RatingsDao,
    private val transactionRunner: TransactionRunner,
    private val apiCache: ApiCacheStore,
    private val json: Json,
    private val ratingsRepository: RatingsRepository,
    private val rankRepository: RankRepository,
    private val titleArt: TitleArtLocalizer,
    private val clock: Clock,
) : BrowseRepository {

    @OptIn(ExperimentalPagingApi::class)
    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> {
        // The language is part of the cache label, so switching it starts a fresh feed instead of
        // mixing English titles into the Arabic pages already on disk.
        val filters = filters.copy(language = TmdbLanguage.title)
        val mediator = BrowseRemoteMediator(
            filters = filters,
            tmdbApi = tmdbApi,
            browseDao = browseDao,
            remoteKeyDao = remoteKeyDao,
            transactionRunner = transactionRunner,
            ratingsRepository = ratingsRepository,
            rankRepository = rankRepository,
            titleArt = titleArt,
            clock = clock,
        )
        return Pager(
            config = browsePagingConfig(),
            remoteMediator = mediator,
            pagingSourceFactory = { browseDao.pagingSource(filters.label) },
        ).flow.map { paging ->
            paging.map { entity -> entity.toSummary() }
                // Hide rows we already know carry too few IMDb votes; un-enriched rows stay visible.
                .filter { summary ->
                    val votes = summary.imdbVotes
                    votes == null || votes >= filters.minImdbVotes
                }
        }
            // The whole paging pipeline (mediator loads, JSON parsing, Room writes) is shifted off
            // the collector's thread: `collectAsLazyPagingItems` collects on main, and without this
            // the remote-mediator work would stall the first frames.
            .flowOn(Dispatchers.Default)
    }

    override suspend fun refresh(filters: BrowseFilters) {
        val filters = filters.copy(language = TmdbLanguage.title)
        transactionRunner.run {
            browseDao.clear(filters.label)
            remoteKeyDao.clear(filters.label)
        }
    }

    override suspend fun genres(kind: MediaKind): List<Genre> {
        val language = TmdbLanguage.title
        val key = "meta:genres:${kind.raw}:$language"
        val cached = apiCache.getFresh(key)?.let { entity ->
            runCatching {
                json.decodeFromString(TmdbGenreListResponse.serializer(), entity.payload)
            }.getOrNull()
        }
        if (cached != null) return cached.genres.map { it.toDomain() }

        val response = tmdbApi.genres(kind = kind.raw, language = language)
        cache(key, json.encodeToString(TmdbGenreListResponse.serializer(), response))
        return response.genres.map { it.toDomain() }
    }

    override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> {
        val language = TmdbLanguage.title
        val key = "meta:providers:${kind.raw}:$region:$language"
        val cached = apiCache.getFresh(key)?.let { entity ->
            runCatching {
                json.decodeFromString(TmdbWatchProvidersResponse.serializer(), entity.payload)
            }.getOrNull()
        }
        if (cached != null) {
            return cached.results.sortedBy { it.displayPriority ?: Int.MAX_VALUE }.map { it.toDomain() }
        }
        val response = tmdbApi.watchProviders(
            kind = kind.raw,
            language = language,
            watchRegion = region,
        )
        cache(key, json.encodeToString(TmdbWatchProvidersResponse.serializer(), response))
        return response.results.sortedBy { it.displayPriority ?: Int.MAX_VALUE }.map { it.toDomain() }
    }

    override suspend fun search(query: String): List<SearchResult> {
        val response = tmdbApi.searchMulti(query = query, language = TmdbLanguage.title)
        // Adult-flagged hits are always dropped (MODIFICATIONS §5.3). Anime series are isolated
        // from the Movies/Series search like every other non-Anime surface; Japanese animation
        // films are ordinary animation movies and stay visible here.
        return response.results.filterNot { it.adult == true }.mapNotNull { dto ->
            if (dto.mediaType == PERSON_MEDIA_TYPE) {
                SearchResult.Person(dto.toPersonSummary())
            } else {
                val summary = dto.toSummary(fallbackMediaType = null)
                if (summary.isAnime()) null else SearchResult.Media(summary)
            }
        }
    }

    override suspend fun searchAnime(query: String): List<SearchResult> {
        val response = tmdbApi.searchMulti(query = query, language = TmdbLanguage.title)
        return response.results.filterNot { it.adult == true }.mapNotNull { dto ->
            if (dto.mediaType == PERSON_MEDIA_TYPE) {
                null
            } else {
                val summary = dto.toSummary(fallbackMediaType = null)
                if (summary.isAnime()) SearchResult.Media(summary) else null
            }
        }
    }

    override suspend fun searchAll(query: String): List<SearchResult> {
        val response = tmdbApi.searchMulti(query = query, language = TmdbLanguage.title)
        return response.results.filterNot { it.adult == true }.mapNotNull { dto ->
            if (dto.mediaType == PERSON_MEDIA_TYPE) {
                SearchResult.Person(dto.toPersonSummary())
            } else {
                SearchResult.Media(dto.toSummary(fallbackMediaType = null))
            }
        }
    }

    override suspend fun personDetail(personId: Long): PersonDetail {
        val response = tmdbApi.person(personId = personId, language = TmdbLanguage.title)
        val summaries = (response.combinedCredits?.cast.orEmpty() + response.combinedCredits?.crew.orEmpty())
            .filter { it.id != personId }
            .filterNot { it.adult == true }
            .distinctBy { it.mediaType.orEmpty() + it.id }
            .map { it.toSummary(fallbackMediaType = null) }
        // Most-watched works first (IMDb vote count when the local cache knows it), then newest.
        val votes = cachedImdbVotesFor(summaries)
        val credits = summaries
            .sortedWith(
                compareByDescending<MediaSummary> { votes[it.libraryRef()] ?: -1 }
                    .thenByDescending { it.releaseDate ?: "" },
            )
            .take(MAX_CREDITS)
        return PersonDetail(
            person = PersonSummary(
                id = response.id,
                name = response.name,
                profilePath = response.profilePath,
                knownForDepartment = response.knownForDepartment,
            ),
            biography = response.biography?.takeIf { it.isNotBlank() },
            birthday = response.birthday,
            placeOfBirth = response.placeOfBirth,
            credits = credits,
        )
    }

    private suspend fun cache(key: String, payload: String) {
        apiCache.put(key = key, payload = payload, ttlMillis = META_TTL_MILLIS)
    }

    /**
     * The vote count of every credit on the page, in two statements instead of two per credit.
     *
     * The page used to ask the cache for each work separately — `externalIdOf` then `ratingOf`, so
     * 2×N statements for one person. The pair of `IN` reads answers the whole page at once and the
     * ranking below keeps the exact same order: a work the cache has never seen still ranks below
     * any work it has.
     */
    private suspend fun cachedImdbVotesFor(summaries: List<MediaSummary>): Map<MediaRef, Int?> {
        if (summaries.isEmpty()) return emptyMap()
        val mediaIds = summaries.map { it.mediaId }.distinct()
        val imdbIds = mediaIds.chunked(MAX_LOOKUP_IDS).flatMap { chunk ->
            ratingsDao.externalIdsOf(chunk)
        }.filter { it.imdbId != null }
        val ratings = imdbIds.mapNotNull { it.imdbId }
            .distinct()
            .chunked(MAX_LOOKUP_IDS)
            .flatMap { chunk -> ratingsDao.ratingsOf(chunk) }
            .associateBy { it.imdbId }
        return imdbIds.associate { external ->
            MediaRef(external.mediaType, external.mediaId) to
                external.imdbId?.let { ratings[it]?.votes }
        }
    }

    private companion object {
        const val MAX_CREDITS = 40
        const val PERSON_MEDIA_TYPE = "person"
        const val META_TTL_MILLIS = 24L * 60 * 60 * 1000

        /** Keeps every `IN (:ids)` list well under SQLite's 999-variable ceiling. */
        const val MAX_LOOKUP_IDS = 500
    }
}

/** The pair that identifies one title: a movie and a show may share a numeric id. */
private fun MediaSummary.libraryRef(): MediaRef = MediaRef(mediaType, mediaId)
