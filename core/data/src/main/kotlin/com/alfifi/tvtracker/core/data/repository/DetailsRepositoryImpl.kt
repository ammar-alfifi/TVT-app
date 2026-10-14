package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.detailsCacheKey
import com.alfifi.tvtracker.core.data.mapper.seasonCacheKey
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.api.WatchmodeApi
import com.alfifi.tvtracker.core.network.model.TmdbRegionProvidersDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Details aggregator: TMDB title payload + IMDb rating + region providers (+ optional Watchmode
 * direct links), assembled once and stored as a single offline-first payload in `detail_cache`.
 */
@Singleton
@Suppress("TooManyFunctions")
class DetailsRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val imdbRatingApi: ImdbRatingApi,
    private val watchmodeApi: WatchmodeApi,
    private val detailCacheDao: DetailCacheDao,
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val json: Json,
) : DetailsRepository {

    override fun observeDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
    ): Flow<MediaDetails?> = detailCacheDao.observe(detailsCacheKey(mediaType, mediaId, language))
        .map { entity -> entity?.decodeDetails(mediaType) }

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
        force: Boolean,
    ): MediaDetails? {
        val key = detailsCacheKey(mediaType, mediaId, language)
        val cached = detailCacheDao.get(key)?.decodePayload()
        if (!force && cached != null && isFresh(cached.fetchedAt)) {
            return cached.toDomain(mediaType)
        }
        return runCatching { fetchDetails(mediaType, mediaId, language) }
            .map { payload ->
                detailCacheDao.put(
                    DetailCacheEntity(
                        cacheKey = key,
                        payload = json.encodeToString(CachedDetailsPayload.serializer(), payload),
                        fetchedAt = payload.fetchedAt,
                    ),
                )
                payload.toDomain(mediaType)
            }
            .getOrElse { cached?.toDomain(mediaType) }
    }

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        language: String,
        force: Boolean,
    ): SeasonDetails {
        val key = seasonCacheKey(mediaId, seasonNumber, language)
        val cached = detailCacheDao.get(key)?.decodeSeason()
        if (!force && cached != null && isFresh(cached.fetchedAt)) {
            return cached.response.toDomain()
        }
        return runCatching {
            val response = tmdbApi.season(id = mediaId, season = seasonNumber, language = language)
            detailCacheDao.put(
                DetailCacheEntity(
                    cacheKey = key,
                    payload = json.encodeToString(TmdbSeasonResponse.serializer(), response),
                    fetchedAt = now(),
                ),
            )
            response.toDomain()
        }.getOrElse { error ->
            cached?.response?.toDomain() ?: throw error
        }
    }

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        userMediaDao.observe(mediaId, mediaType).map { entity -> entity?.toDomain() }

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) =
        updateUserMedia(media) { it.copy(isInWatchlist = inWatchlist) }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) =
        updateUserMedia(media) { it.copy(isLiked = liked) }

    override suspend fun setWatched(media: MediaSummary, watched: Boolean) = updateUserMedia(media) {
        it.copy(isWatched = watched, watchedAt = if (watched) now() else null)
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) =
        updateUserMedia(media) { it.copy(userRating = rating) }

    override suspend fun setReview(media: MediaSummary, review: String?) =
        updateUserMedia(media) { it.copy(review = review?.takeIf { text -> text.isNotBlank() }) }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> =
        episodeDao.observeForShow(showId).map { episodes ->
            episodes.map { EpisodeWatchState(it.season, it.episode, it.isWatched, it.userRating) }
        }

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
    ) = updateEpisode(showId, mediaType, seasonNumber, episodeNumber, episodeId, title, seasonTotal) {
        it.copy(isWatched = watched, watchedAt = if (watched) now() else null)
    }

    override suspend fun setEpisodeRating(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
    ) = updateEpisode(showId, mediaType, seasonNumber, episodeNumber, episodeId, title, null) {
        it.copy(userRating = rating)
    }

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> =
        favoritePersonDao.observe(personId).map { it != null }

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) {
        if (favorite) {
            favoritePersonDao.upsert(
                FavoritePersonEntity(
                    personId = person.id,
                    name = person.name,
                    profilePath = person.profilePath,
                    addedAt = now(),
                ),
            )
        } else {
            favoritePersonDao.remove(person.id)
        }
    }

    private suspend fun fetchDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
    ): CachedDetailsPayload = coroutineScope {
        val details = tmdbApi.details(kind = mediaType, id = mediaId, language = language)
        val imdbId = details.externalIds?.imdbId
        val ratingDeferred = async {
            imdbId?.let { runCatching { imdbRatingApi.rating(it) }.getOrNull() }
        }
        val providersDeferred = async {
            runCatching { tmdbApi.titleWatchProviders(mediaType, mediaId) }.getOrNull()
        }
        val providers = providersDeferred.await()
        val linksDeferred = async { watchmodeLinks(imdbId, providers) }
        CachedDetailsPayload(
            details = details,
            imdbRating = ratingDeferred.await(),
            providers = providers,
            watchmodeLinks = linksDeferred.await(),
            fetchedAt = now(),
        )
    }

    private suspend fun watchmodeLinks(
        imdbId: String?,
        providers: TmdbTitleWatchProvidersResponse?,
    ): Map<String, String> {
        val region = providers?.results?.get(REGION)
        val tmdbNames = region?.providerNames().orEmpty()
            .associateBy { it.normalizeProviderName() }
        if (imdbId.isNullOrBlank() || tmdbNames.isEmpty()) return emptyMap()
        val titleId = runCatching {
            watchmodeApi.search(imdbId).titleResults.firstOrNull()?.id
        }.getOrNull()
        val sources = titleId
            ?.let { id -> runCatching { watchmodeApi.sources(id, REGION) }.getOrNull() }
            .orEmpty()
        return sources.asSequence()
            .filter { it.region == REGION }
            .mapNotNull { source ->
                val name = source.name ?: return@mapNotNull null
                val url = source.webUrl ?: return@mapNotNull null
                // Watchmode spells providers differently ("AppleTV+" vs TMDB's "Apple TV").
                val tmdbName = tmdbNames[name.normalizeProviderName()] ?: return@mapNotNull null
                tmdbName to url
            }
            .toMap()
    }

    private suspend fun updateUserMedia(
        media: MediaSummary,
        transform: (UserMediaEntity) -> UserMediaEntity,
    ) {
        val existing = userMediaDao.get(media.mediaId, media.mediaType) ?: UserMediaEntity(
            mediaId = media.mediaId,
            mediaType = media.mediaType,
            title = media.title,
            posterPath = media.posterPath,
            backdropPath = media.backdropPath,
            userRating = null,
            review = null,
            isLiked = false,
            isInWatchlist = false,
            isWatched = false,
            watchedAt = null,
            releaseDate = media.releaseDate,
            createdAt = now(),
            updatedAt = now(),
        )
        userMediaDao.upsert(transform(existing).copy(updatedAt = now()))
    }

    private suspend fun updateEpisode(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        seasonTotal: Int?,
        transform: (EpisodeEntity) -> EpisodeEntity,
    ) {
        val existing = episodeDao.get(showId, seasonNumber, episodeNumber) ?: EpisodeEntity(
            episodeId = episodeId,
            showId = showId,
            mediaType = mediaType,
            season = seasonNumber,
            episode = episodeNumber,
            title = title,
            isWatched = false,
            watchedAt = null,
            userRating = null,
            seasonTotal = seasonTotal,
        )
        // Rating an episode must not wipe the season size learned when it was marked watched.
        val merged = if (seasonTotal != null) existing.copy(seasonTotal = seasonTotal) else existing
        episodeDao.upsertAll(listOf(transform(merged)))
    }

    private fun DetailCacheEntity.decodeDetails(mediaType: String): MediaDetails? =
        decodePayload()?.toDomain(mediaType)

    private fun DetailCacheEntity.decodePayload(): CachedDetailsPayload? =
        runCatching { json.decodeFromString(CachedDetailsPayload.serializer(), payload) }.getOrNull()

    private fun DetailCacheEntity.decodeSeason(): CachedSeason? =
        runCatching { json.decodeFromString(TmdbSeasonResponse.serializer(), payload) }
            .getOrNull()
            ?.let { CachedSeason(it, fetchedAt) }

    private fun isFresh(fetchedAt: Long): Boolean = now() - fetchedAt < DETAILS_TTL_MILLIS

    private fun now(): Long = System.currentTimeMillis()

    private data class CachedSeason(val response: TmdbSeasonResponse, val fetchedAt: Long)

    private fun UserMediaEntity.toDomain(): UserMediaState = UserMediaState(
        mediaId = mediaId,
        mediaType = mediaType,
        userRating = userRating,
        review = review,
        isLiked = isLiked,
        isInWatchlist = isInWatchlist,
        isWatched = isWatched,
        watchedAt = watchedAt,
    )

    private companion object {
        const val REGION = "SA"
        const val DETAILS_TTL_MILLIS = 24L * 60 * 60 * 1000
    }
}

private fun TmdbRegionProvidersDto.providerNames(): Set<String> = buildSet {
    addAll(flatrate.map { it.providerName })
    addAll(rent.map { it.providerName })
    addAll(buy.map { it.providerName })
    addAll(free.map { it.providerName })
    addAll(ads.map { it.providerName })
}

/** Case- and punctuation-insensitive key so "Apple TV" and "AppleTV+" are the same provider. */
private fun String.normalizeProviderName(): String = lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
