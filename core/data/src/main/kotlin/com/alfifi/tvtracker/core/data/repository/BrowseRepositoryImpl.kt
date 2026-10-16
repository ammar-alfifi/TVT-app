package com.alfifi.tvtracker.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toPersonSummary
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first browse implementation: Room is the single source of truth for feeds (refilled by
 * [BrowseRemoteMediator]); slowly-changing metadata (genres, providers) is cached with a long TTL.
 */
@Singleton
class BrowseRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val remoteKeyDao: RemoteKeyDao,
    private val transactionRunner: TransactionRunner,
    private val apiCache: ApiCacheStore,
    private val json: Json,
    private val ratingsRepository: RatingsRepository,
) : BrowseRepository {

    @OptIn(ExperimentalPagingApi::class)
    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> {
        val mediator = BrowseRemoteMediator(
            filters = filters,
            tmdbApi = tmdbApi,
            browseDao = browseDao,
            remoteKeyDao = remoteKeyDao,
            transactionRunner = transactionRunner,
            ratingsRepository = ratingsRepository,
        )
        return Pager(
            config = PagingConfig(
                pageSize = BrowsePaging.PAGE_SIZE,
                initialLoadSize = BrowsePaging.PAGE_SIZE,
                enablePlaceholders = false,
                prefetchDistance = PREFETCH_DISTANCE,
            ),
            remoteMediator = mediator,
            pagingSourceFactory = { browseDao.pagingSource(filters.label) },
        ).flow.map { paging -> paging.map { entity -> entity.toSummary() } }
    }

    override suspend fun refresh(filters: BrowseFilters) {
        transactionRunner.run {
            browseDao.clear(filters.label)
            remoteKeyDao.clear(filters.label)
        }
    }

    override suspend fun genres(kind: MediaKind, language: String): List<Genre> {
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

    override suspend fun watchProviders(
        kind: MediaKind,
        region: String,
        language: String,
    ): List<WatchProvider> {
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

    override suspend fun search(query: String, language: String): List<SearchResult> {
        val response = tmdbApi.searchMulti(query = query, language = language)
        // Adult-flagged hits are always dropped (MODIFICATIONS §5.3).
        return response.results.filterNot { it.adult == true }.map { dto ->
            if (dto.mediaType == PERSON_MEDIA_TYPE) {
                SearchResult.Person(dto.toPersonSummary())
            } else {
                SearchResult.Media(dto.toSummary(fallbackMediaType = null))
            }
        }
    }

    override suspend fun personDetail(personId: Long, language: String): PersonDetail {
        val response = tmdbApi.person(personId = personId, language = language)
        val credits = (response.combinedCredits?.cast.orEmpty() + response.combinedCredits?.crew.orEmpty())
            .filter { it.id != personId }
            .filterNot { it.adult == true }
            .distinctBy { it.mediaType.orEmpty() + it.id }
            .sortedByDescending { it.popularity ?: 0.0 }
            .take(MAX_CREDITS)
            .map { it.toSummary(fallbackMediaType = null) }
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

    private companion object {
        const val PREFETCH_DISTANCE = 4
        const val MAX_CREDITS = 40
        const val PERSON_MEDIA_TYPE = "person"
        const val META_TTL_MILLIS = 24L * 60 * 60 * 1000
    }
}
