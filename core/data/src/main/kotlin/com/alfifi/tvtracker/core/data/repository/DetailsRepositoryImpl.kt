package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.di.ApplicationScope
import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.detailsCacheKey
import com.alfifi.tvtracker.core.data.mapper.seasonCacheKey
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.SeasonNumberingResolver
import com.alfifi.tvtracker.core.data.resolver.SpineSource
import com.alfifi.tvtracker.core.data.resolver.reconcileAirDate
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.ImdbParentsGuideApi
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.ImdbParentsGuideResponse
import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Details aggregator: TMDB title payload + IMDb rating + region providers, assembled once and
 * stored as a single offline-first payload in `detail_cache`.
 */
@Singleton
@Suppress("TooManyFunctions")
class DetailsRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val imdbRatingApi: ImdbRatingApi,
    private val parentsGuideApi: ImdbParentsGuideApi,
    private val ratingsRepository: RatingsRepository,
    private val detailCacheDao: DetailCacheDao,
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val apiCache: ApiCacheStore,
    private val json: Json,
    private val transactionRunner: TransactionRunner,
    private val seasonNumberingResolver: SeasonNumberingResolver,
    private val episodeAirDates: EpisodeAirDateSource,
    private val seasonNumberingDao: SeasonNumberingDao,
    @ApplicationScope private val scope: CoroutineScope,
) : DetailsRepository {

    /** Seasons with a background resolve in flight, so repeated emissions do not duplicate it. */
    private val backfillInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Sealed seasons already read from Room, so a repeated details open does not re-pay one
     * seal + numbers query per season. Only sealed results are stored: an unsealed season is
     * never cached, because the background backfill may seal it at any moment and the next
     * open must see that. Entries are evicted when [season] re-resolves a season, the one
     * path in this class that can replace a seal.
     *
     * Bounded LRU ([SEALED_CACHE_CAP] entries, access-ordered so hot shows stay resident):
     * [cacheSealed] drops the eldest entry whenever a put exceeds the cap, so memory cannot
     * grow without bound however many shows are opened. LRU over write-through invalidation
     * because a seal can also be replaced by resolver callers outside this class sharing
     * the DAO — no invalidation hook can see those; the cap still bounds the stale window
     * to resident entries, and an evicted season simply re-reads Room once. The synchronized
     * wrapper makes the access-ordered map safe for racing details opens; the size check
     * and eldest removal run inside one synchronized block on the map itself.
     */
    private val sealedSeasonCache: MutableMap<SealedSeasonKey, CachedSeal> =
        java.util.Collections.synchronizedMap(LinkedHashMap(16, 0.75f, true))

    /** Puts one sealed season, evicting eldest entries until the cap holds again. */
    private fun cacheSealed(key: SealedSeasonKey, value: CachedSeal) {
        synchronized(sealedSeasonCache) {
            sealedSeasonCache[key] = value
            while (sealedSeasonCache.size > SEALED_CACHE_CAP) {
                sealedSeasonCache.remove(sealedSeasonCache.keys.first())
            }
        }
    }

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> {
        val cached = detailCacheDao.observe(detailsCacheKey(mediaType, mediaId))
        // A series' canonical counts come from the numbering seals: the background resolve
        // writes them after the first cache emission, so without observing the seal table the
        // screen and every share built from it stayed on TMDB's counts until a reopen.
        val source = if (mediaType == TV) {
            combine(
                cached,
                seasonNumberingDao.observeSeals(mediaId, mediaType),
            ) { entity, _ -> entity }
        } else {
            cached
        }
        return source
            .map { entity -> entity?.decodeDetails(mediaType)?.withSealedCounts() }
            // Decoding the cached aggregate is CPU work; never run it on the collector (Main).
            .flowOn(Dispatchers.Default)
    }

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? {
        // One snapshot for key, request language and the stored row's language: a switch
        // mid-fetch must not file this payload under the other language's key.
        val languages = TmdbLanguage.snapshot()
        val key = detailsCacheKey(mediaType, mediaId, languages)
        val cached = detailCacheDao.get(key)?.decodePayload()
        if (!force && cached != null && isFresh(cached.fetchedAt)) {
            return cached.toDomain(mediaType).withSealedCounts()
        }
        return runCatchingCancellable { fetchDetails(mediaType, mediaId, languages) }
            .map { payload ->
                detailCacheDao.put(
                    DetailCacheEntity(
                        cacheKey = key,
                        payload = json.encodeToString(CachedDetailsPayload.serializer(), payload),
                        fetchedAt = payload.fetchedAt,
                    ),
                )
                val details = payload.toDomain(mediaType)
                // Opening a title in a new language also fixes its library card, so the grid does
                // not keep the old name until the next bulk pass.
                details.title.takeIf { it.isNotBlank() && it != "—" }?.let { title ->
                    userMediaDao.updateLocalized(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        title = title,
                        posterPath = details.posterPath,
                        backdropPath = details.backdropPath,
                        language = languages.title,
                        genreIds = details.genres.map { it.id }.takeIf { it.isNotEmpty() }
                            ?.joinToString(","),
                        originCountries = details.originCountries.takeIf { it.isNotEmpty() }
                            ?.joinToString(","),
                        originalLanguage = details.originalLanguage,
                    )
                }
                details
            }
            .getOrElse { cached?.toDomain(mediaType) }
            ?.withSealedCounts()
    }

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        force: Boolean,
    ): SeasonDetails {
        val languages = TmdbLanguage.snapshot()
        val key = seasonCacheKey(mediaId, seasonNumber, languages)
        val cached = detailCacheDao.get(key)?.decodeSeason()
        val response = if (!force && cached != null && isFresh(cached.fetchedAt)) {
            cached.response
        } else {
            runCatchingCancellable {
                val fresh = tmdbApi.season(
                    id = mediaId,
                    season = seasonNumber,
                    language = languages.title,
                )
                detailCacheDao.put(
                    DetailCacheEntity(
                        cacheKey = key,
                        payload = json.encodeToString(TmdbSeasonResponse.serializer(), fresh),
                        fetchedAt = now(),
                    ),
                )
                fresh
            }.getOrElse { error ->
                cached?.response ?: throw error
            }
        }
        val listing = response.toDomain().episodes
        val spine = seasonNumberingResolver.season(
            mediaId = mediaId,
            mediaType = TV,
            season = seasonNumber,
            listing = listing,
        )
        // The resolve may have replaced this season's seal; the cached count is stale from
        // here on, so the next details open re-reads it (once) from Room.
        sealedSeasonCache.remove(SealedSeasonKey(mediaId, TV, seasonNumber))
        return SeasonDetails(
            seasonNumber = response.seasonNumber,
            name = response.name,
            overview = response.overview?.takeIf { it.isNotBlank() },
            posterPath = response.posterPath,
            episodes = spineEpisodes(mediaId, seasonNumber, spine.numbers, spine.metadata),
            numbers = spine.numbers,
            // A catalog fallback whose numbers are not TMDB's own: the IMDb scores are numbered
            // differently from the rows, so drawing them would attach a score to the wrong episode.
            ratingsUnavailable = spine.source == SpineSource.CATALOG &&
                spine.numbers != listing.map { it.episodeNumber }.filter { it >= 1 }.distinct().sorted(),
        )
    }

    /**
     * The season's rows: one per spine number (metadata when the alignment proves it), then the
     * orphans the user already has in Room. An orphan is never dropped and never counted: it is
     * shown last so its mark can be seen and cancelled.
     */
    private suspend fun spineEpisodes(
        mediaId: Long,
        seasonNumber: Int,
        numbers: List<Int>,
        metadata: Map<Int, EpisodeItem?>,
    ): List<EpisodeItem> {
        // TVmaze lends the correct calendar day when TMDB's date-only value is the linear
        // listing (a Friday drop under Sunday); without TMDB dates there is nothing to
        // cross-check, so the lookup is skipped entirely.
        val airInfo = if (metadata.values.any { it?.airDate != null }) {
            episodeAirDates.airInfo(mediaId)
        } else {
            emptyMap()
        }
        val spine = numbers.map { number ->
            val item = metadata[number] ?: EpisodeItem(
                episodeId = null,
                seasonNumber = seasonNumber,
                episodeNumber = number,
                name = null,
                overview = null,
                stillPath = null,
                airDate = null,
                runtime = null,
            )
            val choice = reconcileAirDate(item.airDate, airInfo[seasonNumber to number])
            if (choice.displayDate == item.airDate) item else item.copy(airDate = choice.displayDate)
        }
        val orphans = episodeDao.allForShow(mediaId, TV)
            .filter { it.season == seasonNumber && it.episode !in numbers }
            .sortedBy { it.episode }
            .map {
                EpisodeItem(
                    episodeId = it.episodeId,
                    seasonNumber = it.season,
                    episodeNumber = it.episode,
                    name = it.title,
                    overview = null,
                    stillPath = it.stillPath,
                    airDate = null,
                    runtime = null,
                )
            }
        return spine + orphans
    }

    /**
     * Overlays the sealed counts on the TMDB season rows, and recomputes the series total from
     * them: the seal is the canonical count, and before it exists the TMDB season count is all
     * there is (no claim beyond it). Specials (season 0) stay out of both.
     *
     * Seasons without a seal are resolved in the background, a few at a time, so the screen draws
     * the TMDB numbers immediately and corrects itself when the spine arrives. Nothing is awaited
     * here; a failed resolve still writes a short-lived seal, so the next open does not ask again.
     */
    private suspend fun MediaDetails.withSealedCounts(): MediaDetails {
        if (!isSeries) return this
        val unsealed = mutableListOf<Int>()
        val numbered = seasons.map { summary ->
            if (summary.seasonNumber < 1) return@map summary
            val key = SealedSeasonKey(mediaId, mediaType, summary.seasonNumber)
            sealedSeasonCache[key]?.let { cached ->
                return@map summary.copy(episodeCount = cached.count, numbers = cached.numbers)
            }
            val seal = seasonNumberingDao.seal(mediaId, mediaType, summary.seasonNumber)
                ?.takeIf { it.sealedAt != null }
            if (seal == null) {
                unsealed += summary.seasonNumber
                return@map summary
            }
            val numbers = seasonNumberingDao.numbers(mediaId, mediaType, summary.seasonNumber)
                .map { it.episode }
            cacheSealed(key, CachedSeal(count = seal.count, numbers = numbers))
            summary.copy(episodeCount = seal.count, numbers = numbers)
        }
        val regular = numbered.filter { it.seasonNumber >= 1 }
        backfillNumbering(mediaId, mediaType, unsealed)
        return copy(
            seasons = numbered,
            numberOfEpisodes = if (regular.isEmpty()) numberOfEpisodes else numbered.regularEpisodeTotal(),
        )
    }

    private fun backfillNumbering(mediaId: Long, mediaType: String, seasons: List<Int>) {
        if (seasons.isEmpty()) return
        scope.launch {
            seasons.mapParallel(BACKFILL_LIMIT) { season ->
                val key = "$mediaId|$mediaType|$season"
                if (!backfillInFlight.add(key)) return@mapParallel
                try {
                    seasonNumberingResolver.season(mediaId, mediaType, season)
                } finally {
                    backfillInFlight.remove(key)
                }
            }
        }
    }

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        userMediaDao.observe(mediaId, mediaType).map { entity -> entity?.toDomain() }

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) =
        updateUserMedia(media) { it.copy(isInWatchlist = inWatchlist) }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) =
        updateUserMedia(media) { it.copy(isLiked = liked) }

    override suspend fun setWatched(
        media: MediaSummary,
        watched: Boolean,
        watchedAt: Long?,
    ) = updateUserMedia(media) {
        // A future date is not a viewing: it would land in next month's counters and in a streak
        // that has not happened. The episode path clamps for the same reason.
        it.copy(
            isWatched = watched,
            watchedAt = if (watched) (watchedAt ?: now()).coerceAtMost(now()) else null,
        )
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) =
        updateUserMedia(media) { existing ->
            // The repository is the snap point: a caller with an unsnapped source (a slider's
            // raw float, an import) must not be able to store off-grid values.
            val snapped = RatingScale.normalize(rating)
            existing.copy(
                userRating = snapped,
                ratedAt = ratingDate(existing.userRating, existing.ratedAt, snapped),
            )
        }

    override suspend fun setReview(media: MediaSummary, review: String?) =
        updateUserMedia(media) { it.copy(review = review?.takeIf { text -> text.isNotBlank() }) }

    override suspend fun setPersonal(
        media: MediaSummary,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = updateUserMedia(media) { existing ->
        val snapped = RatingScale.normalize(rating)
        existing.copy(
            userRating = snapped,
            ratedAt = ratingDate(existing.userRating, existing.ratedAt, snapped),
            isLiked = isLiked,
            review = review?.takeIf { text -> text.isNotBlank() },
        )
    }

    override suspend fun rememberTitle(media: MediaSummary) = updateUserMedia(media) { it }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> =
        episodeDao.observeForShow(showId, "tv").map { episodes ->
            episodes.map {
                EpisodeWatchState(
                    seasonNumber = it.season,
                    episodeNumber = it.episode,
                    isWatched = it.isWatched,
                    userRating = it.userRating,
                    watchedAt = it.watchedAt,
                    isLiked = it.isLiked,
                    review = it.review,
                )
            }
        }

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) = setEpisodesWatched(
        showId = showId,
        mediaType = mediaType,
        episodes = listOf(
            EpisodeMark(
                season = seasonNumber,
                number = episodeNumber,
                episodeId = episodeId,
                title = title,
                seasonTotal = seasonTotal,
                stillPath = stillPath,
            ),
        ),
        watched = watched,
        watchedAt = watchedAt,
    )

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) {
        if (episodes.isEmpty()) return
        // A future date is not a viewing: clamp it, otherwise the month card counts next month.
        val requestedDate = watchedAt?.coerceAtMost(now())
        transactionRunner.run {
            val existing = episodeDao.allForShow(showId, mediaType)
                .associateBy { it.season to it.episode }
            // Only unchecking an episode that counts toward completion reopens the series.
            // Marking an episode never un-completes it: the contract says a mark after finishing
            // leaves the title flag alone. Specials and rows outside a sealed spine never counted
            // toward completion, so touching them cannot break it either.
            val completionBroken = !watched && episodes.any { mark ->
                existing[mark.season to mark.number]?.isWatched == true &&
                    seasonNumberingDao.countsTowardCompletion(
                        showId,
                        mediaType,
                        mark.season,
                        mark.number,
                    )
            }
            val rows = episodes.map { mark ->
                val current = existing[mark.season to mark.number]
                val base = current ?: EpisodeEntity(
                    episodeId = mark.episodeId,
                    showId = showId,
                    mediaType = mediaType,
                    season = mark.season,
                    episode = mark.number,
                    title = mark.title,
                    isWatched = false,
                    watchedAt = null,
                    userRating = null,
                )
                base.copy(
                    // The listing's id wins whenever it has one; a write that carries none keeps
                    // whatever the row already stored instead of blanking it.
                    episodeId = mark.episodeId ?: base.episodeId,
                    title = mark.title ?: base.title,
                    isWatched = watched,
                    // Re-marking (bulk «شاهدت حتى هنا», a season pass) must not restamp episodes
                    // that already carry a date: the old code wrote «now» over real history.
                    watchedAt = markDate(watched, requestedDate, current),
                    seasonTotal = mark.seasonTotal ?: base.seasonTotal,
                    stillPath = mark.stillPath ?: base.stillPath,
                )
            }
            episodeDao.upsertAll(rows)
            if (completionBroken) reopenCompletedSeries(showId, mediaType)
        }
    }

    override suspend fun watchedEpisodeCount(showId: Long): Int = episodeDao.countWatched(showId)

    /**
     * The completion check and its write in one transaction: the count and the flag update
     * must not straddle another writer unmarking an episode in between (check-then-act across
     * two suspensions completed series with a hole in them).
     */
    override suspend fun completeIfAllEpisodesWatched(media: MediaSummary, totalEpisodes: Int?) {
        val total = totalEpisodes?.takeIf { it > 0 } ?: return
        transactionRunner.run {
            if (episodeDao.countWatched(media.mediaId) < total) return@run
            // A series already completed keeps its own completion date: marking a special or a
            // rewatch must not restamp it with «now».
            if (userMediaDao.get(media.mediaId, media.mediaType)?.isWatched == true) return@run
            setWatched(media, watched = true)
        }
    }

    /**
     * The date an episode mark carries: none when unmarked, the requested (already clamped) date
     * when one was given, and the date it already had otherwise.
     */
    private fun markDate(watched: Boolean, requested: Long?, current: EpisodeEntity?): Long? = when {
        !watched -> null
        requested != null -> requested
        else -> current?.watchedAt ?: now()
    }

    /**
     * Unchecking a counted episode invalidates a whole-series completion: the series is no longer
     * complete, so its title flag and date are cleared (and the aggregated series entry in the
     * watch log gives way to its episodes again). Marking an episode after finishing never clears
     * the title flag, and bulk completion sets the title after its episodes either way.
     */
    private suspend fun reopenCompletedSeries(showId: Long, mediaType: String) {
        // Same read-modify-write as updateUserMedia: one transaction (joining the caller's when
        // nested), so a concurrent rating/like write cannot be overwritten by this stale copy.
        transactionRunner.run {
            val row = userMediaDao.get(showId, mediaType) ?: return@run
            if (!row.isWatched) return@run
            userMediaDao.upsert(row.copy(isWatched = false, watchedAt = null, updatedAt = now()))
        }
    }

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = updateEpisode(showId, mediaType, seasonNumber, episodeNumber, episodeId, title, null, null) {
        val snapped = RatingScale.normalize(rating)
        it.copy(
            userRating = snapped,
            isLiked = isLiked,
            review = review,
            ratedAt = ratingDate(it.userRating, it.ratedAt, snapped),
        )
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

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? {
        val key = ApiCacheStore.keyFor("parents-guide", imdbId)
        // A cached empty guide is still a valid answer: returning before the null coalesce stops
        // every reopen from paying the slow server probe again.
        val cached = apiCache.getFresh(key)
        if (cached != null) {
            return runCatchingCancellable {
                json.decodeFromString(ImdbParentsGuideResponse.serializer(), cached.payload)
            }.getOrNull()?.toDomain()
        }
        return fetchParentsGuide(key, imdbId)
    }

    private suspend fun fetchParentsGuide(key: String, imdbId: String): ParentsGuide? {
        val response = runCatchingCancellable { parentsGuideApi.guide(imdbId) }.getOrNull() ?: return null
        val guide = response.toDomain()
        apiCache.put(
            key = key,
            payload = json.encodeToString(ImdbParentsGuideResponse.serializer(), response),
            ttlMillis = if (guide != null) PARENTS_GUIDE_TTL_MILLIS else PARENTS_GUIDE_MISS_TTL_MILLIS,
        )
        return guide
    }

    private suspend fun fetchDetails(
        mediaType: String,
        mediaId: Long,
        languages: TmdbLanguage.Snapshot,
    ): CachedDetailsPayload = coroutineScope {
        // التفاصيل والمزوّدون والمراجعات مستقلة عن بعضها → تُطلب كلها معاً في جولة واحدة،
        // بدل انتظار التفاصيل ثم إطلاق الاثنين الآخرين (توفير جولة كاملة على كل فتح أول).
        val detailsDeferred = async {
            tmdbApi.details(
                kind = mediaType,
                id = mediaId,
                language = languages.title,
            )
        }
        val providersDeferred = async {
            runCatchingCancellable { tmdbApi.titleWatchProviders(mediaType, mediaId) }.getOrNull()
        }
        // Reviews are fetched in English: the detail language filter would hide them (TMDB
        // filters reviews by language, not just the title metadata).
        val reviewsDeferred = async {
            runCatchingCancellable { tmdbApi.reviews(mediaType, mediaId) }.getOrNull()
        }
        val details = detailsDeferred.await()
        val imdbId = details.externalIds?.imdbId
        val ratingDeferred = async {
            imdbId?.let { resolveRating(it, mediaType) }
        }
        val rating = ratingDeferred.await()
        // Persist the IMDb id/rating so browse/library snapshots can be enriched without re-asking.
        runCatchingCancellable {
            ratingsRepository.rememberTitle(
                mediaType = mediaType,
                mediaId = mediaId,
                imdbId = imdbId,
                rating = rating?.rating?.let { RatingValue(it, rating.votes, RatingSource.IMDB) },
            )
        }
        val reviews = reviewsDeferred.await()
        CachedDetailsPayload(
            details = if (reviews != null && reviews.results.isNotEmpty()) {
                details.copy(reviews = reviews)
            } else {
                details
            },
            imdbRating = rating,
            providers = providersDeferred.await(),
            fetchedAt = now(),
        )
    }

    /**
     * Source priority (MODIFICATIONS §1): the repository's individual chain (Cinemeta → shards →
     * live) first, then the live proxy directly as the caller's last resort. Null when nothing
     * answers, so only then does the UI use the distinguished TMDB score.
     */
    private suspend fun resolveRating(imdbId: String, mediaType: String): ImdbRatingResponse? {
        val fromRepository = runCatchingCancellable { ratingsRepository.ratingFor(imdbId, mediaType) }.getOrNull()
        if (fromRepository != null) {
            return ImdbRatingResponse(
                rating = fromRepository.value,
                votes = fromRepository.votes,
                source = fromRepository.source.raw,
            )
        }
        return runCatchingCancellable { imdbRatingApi.rating(imdbId) }.getOrNull()
    }

    /**
     * Applies [transform] to the title's personal row.
     *
     * The read and the write are one transaction: `upsert` writes every column, so a second writer
     * that read the same snapshot before this one committed would otherwise put its own stale copy
     * back and silently drop the first field. Called from separate `viewModelScope` jobs (the heart,
     * the sheet's rating/like/review trio), so the window is real.
     */
    private suspend fun updateUserMedia(
        media: MediaSummary,
        transform: (UserMediaEntity) -> UserMediaEntity,
    ) = transactionRunner.run {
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
            genres = media.genreIds.takeIf { it.isNotEmpty() }?.joinToString(","),
            originCountries = media.originCountries.takeIf { it.isNotEmpty() }?.joinToString(","),
            originalLanguage = media.originalLanguage,
            runtimeMinutes = media.runtimeMinutes,
            createdAt = now(),
            updatedAt = now(),
            lang = TmdbLanguage.title,
        )
        // Refresh the taste-map snapshots whenever the caller knows them.
        val merged = existing.copy(
            genres = media.genreIds.takeIf { it.isNotEmpty() }?.joinToString(",") ?: existing.genres,
            originCountries = media.originCountries.takeIf { it.isNotEmpty() }?.joinToString(",")
                ?: existing.originCountries,
            originalLanguage = media.originalLanguage ?: existing.originalLanguage,
            runtimeMinutes = media.runtimeMinutes ?: existing.runtimeMinutes,
        )
        userMediaDao.upsert(transform(merged).copy(updatedAt = now()))
    }

    /**
     * Applies [transform] to one episode's row.
     *
     * Read and write are one transaction for the same reason [updateUserMedia] needs one: the
     * upsert writes every column, and the rating sheet and a watch tick arrive as separate jobs.
     * Without it, saving a score could write back a snapshot taken before the tick and drop it.
     */
    private suspend fun updateEpisode(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        seasonTotal: Int?,
        stillPath: String?,
        transform: (EpisodeEntity) -> EpisodeEntity,
    ) = transactionRunner.run {
        val existing = episodeDao.get(showId, mediaType, seasonNumber, episodeNumber) ?: EpisodeEntity(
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
            stillPath = stillPath,
        )
        // Rating an episode must not wipe the season size learned when it was marked watched; the
        // same holds for its still, which only the episode list carries.
        val merged = existing.copy(
            episodeId = episodeId ?: existing.episodeId,
            title = title ?: existing.title,
            seasonTotal = seasonTotal ?: existing.seasonTotal,
            stillPath = stillPath ?: existing.stillPath,
        )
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

    private fun isFresh(fetchedAt: Long): Boolean = now() - fetchedAt in 0 until DETAILS_TTL_MILLIS

    /**
     * The one rule for a rating date: the first score stamps it, and every later edit — a changed
     * score, the heart or the review — keeps the stored date so «تقييماتي» never re-dates an old
     * rating to today. Clearing the score clears the date; a row rated before the column existed
     * stays undated on edit instead of being stamped with the edit time.
     */
    private fun ratingDate(previousRating: Double?, previousRatedAt: Long?, newRating: Double?): Long? =
        when {
            newRating == null -> null
            previousRatedAt != null -> previousRatedAt
            previousRating == null -> now()
            else -> null
        }

    private fun now(): Long = System.currentTimeMillis()

    private data class CachedSeason(val response: TmdbSeasonResponse, val fetchedAt: Long)

    private data class SealedSeasonKey(val mediaId: Long, val mediaType: String, val seasonNumber: Int)

    private data class CachedSeal(val count: Int, val numbers: List<Int>)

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
        const val TV = "tv"
        const val DETAILS_TTL_MILLIS = 24L * 60 * 60 * 1000
        const val PARENTS_GUIDE_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

        /** A title whose guide came back empty is re-asked after half an hour, not on every open. */
        const val PARENTS_GUIDE_MISS_TTL_MILLIS = 30L * 60 * 1000

        /** Small on purpose: a details screen must not turn into a season crawler. */
        const val BACKFILL_LIMIT = 4

        /**
         * Cap for [sealedSeasonCache]: at ~tens of episode numbers per entry, 256 sealed
         * seasons is a few hundred KB worst case — far beyond one details screen, small
         * enough that the eldest eviction is never felt mid-visit.
         */
        const val SEALED_CACHE_CAP = 256
    }
}
