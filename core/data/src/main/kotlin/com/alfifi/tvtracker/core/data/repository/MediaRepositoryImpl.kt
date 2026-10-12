package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.MediaSnapshotDao
import com.alfifi.tvtracker.core.database.entity.MediaSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.MediaType
import com.alfifi.tvtracker.core.domain.base.Failure
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.repository.MediaRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first repository over the unified TMDB proxy:
 *  - the snapshot table is the authoritative offline fallback,
 *  - the raw payload is cached (6h TTL, parity with the web app) for Stage 2's RemoteMediator.
 */
@Singleton
class MediaRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val snapshotDao: MediaSnapshotDao,
    private val apiCache: ApiCacheStore,
    private val json: Json,
) : MediaRepository {

    override suspend fun trendingMovies(
        language: String,
        refresh: Boolean,
    ): List<MediaSummary> = trending(MediaType.MOVIE, language, refresh)

    override suspend fun trendingSeries(
        language: String,
        refresh: Boolean,
    ): List<MediaSummary> = trending(MediaType.SERIES, language, refresh)

    private suspend fun trending(
        type: MediaType,
        language: String,
        refresh: Boolean,
    ): List<MediaSummary> {
        val cacheKey = "trending:${type.raw}:$language:week:p1"
        val cached = snapshotDao.listByType(type.raw)

        if (cached.isNotEmpty() && !refresh) {
            return cached.map(MediaSnapshotEntity::toSummary)
        }

        return try {
            val paged = when (type) {
                MediaType.MOVIE -> tmdbApi.trendingMovies(language = language)
                MediaType.SERIES -> tmdbApi.trendingSeries(language = language)
            }
            val snapshots = paged.results.map { it.toSnapshot(type.raw) }
            snapshotDao.upsertAll(snapshots)
            apiCache.put(cacheKey, json.encodeToString(TmdbPagedResponse.serializer(), paged))
            snapshots.map { it.toSummary() }
        } catch (e: IOException) {
            fallbackToSnapshotOrThrow(cached) { Failure.NoInternet(e.message) }
        } catch (e: HttpException) {
            fallbackToSnapshotOrThrow(cached) { Failure.Api("TMDB HTTP " + e.code()) }
        } catch (e: TimeoutException) {
            fallbackToSnapshotOrThrow(cached) { Failure.Timeout(e.message) }
        }
    }
}

fun TmdbMediaDto.toSnapshot(mediaType: String): MediaSnapshotEntity = MediaSnapshotEntity(
    mediaId = id,
    mediaType = mediaType,
    title = title ?: name ?: originalTitle ?: originalName ?: "",
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    voteAverage = voteAverage,
    releaseDate = releaseDate ?: firstAirDate,
    fetchedAt = System.currentTimeMillis(),
)

fun MediaSnapshotEntity.toSummary(): MediaSummary = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = null,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    voteAverage = voteAverage,
    releaseDate = releaseDate,
)

private inline fun fallbackToSnapshotOrThrow(
    cached: List<MediaSnapshotEntity>,
    build: () -> Failure,
): List<MediaSummary> = cached.map(MediaSnapshotEntity::toSummary).ifEmpty { throw build() }
