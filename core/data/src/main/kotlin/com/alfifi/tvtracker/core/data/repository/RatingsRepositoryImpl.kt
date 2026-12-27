package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.di.ApplicationScope
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.CinemetaApi
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.ImdbShardApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * IMDb-first ratings. The aggregated statistics store (`/api/db/v1`) is the first source for every
 * access pattern; the published shards and the rest of the chain below are its fallback.
 *
 * There are three source chains, chosen by access pattern:
 *  - bulk (browse/library): the stats store (batched, ≤50 ids) first, then shards — one request per
 *    shard covers thousands of ids and carries both the score and the vote count — then Cinemeta for
 *    whatever the shards missed, then the live proxy.
 *  - individual (details): the stats store first, then the folder and Cinemeta probed concurrently —
 *    the folder wins on accuracy (bit-exact against the official dataset; Cinemeta drifts and carries
 *    no votes) while Cinemeta covers brand-new titles the folder has not published — then the live
 *    proxy.
 *  - episodes (one season): the stats store's season endpoint first — it answers the whole season in
 *    one request, already carrying IMDb scores and votes — then, when the store has no episode index
 *    for the show, a TMDB bridge that discovers the episode `tt…` ids, then the legacy shards + live
 *    chain over the episode ids already cached for the season.
 *
 * Everything is best-effort: a transient failure never wipes a rating we already hold, a failed or
 * missing stats-store answer simply hands the id to the chain above, and a title no IMDb source can
 * score is left un-enriched rather than labelled with a TMDB score.
 */
@Singleton
@Suppress("TooManyFunctions") // one small helper per pipeline stage keeps the repository readable.
class RatingsRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val shardApi: ImdbShardApi,
    private val cinemetaApi: CinemetaApi,
    private val imdbRatingApi: ImdbRatingApi,
    private val dbApi: DbApi,
    private val ratingsDao: RatingsDao,
    private val seasonNumberingDao: SeasonNumberingDao,
    private val clock: Clock,
    private val transactionRunner: TransactionRunner,
    @ApplicationScope private val scope: kotlinx.coroutines.CoroutineScope,
) : RatingsRepository {

    /**
     * Shards already downloaded this session (each holds thousands of ids). Bounded LRU: the map
     * would otherwise grow without limit, and it is written from several enrichment coroutines at
     * once, so every access is guarded by [shardMutex].
     */
    private val shardMemory = object : LinkedHashMap<String, Map<String, List<Double>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, List<Double>>>): Boolean =
            size > MAX_SHARDS_IN_MEMORY
    }
    private val shardMutex = Mutex()

    /** `version.json` value (the shards' generation timestamp) and when we last read it. */
    @Volatile
    private var cachedVersion: Long? = null

    @Volatile
    private var cachedVersionAt: Long = 0L

    /**
     * When `version.json` was last *attempted*, success or failure.
     *
     * [cachedVersionAt] alone cannot throttle a failure: the freshness test starts from
     * `cachedVersion`, which stays null when the host never answered, so every rating lookup would
     * ask again. A single unreachable host then turns one list import into thousands of requests —
     * measured at over eleven thousand before the app ran out of memory.
     */
    @Volatile
    private var versionAttemptedAt: Long = 0L

    override suspend fun enrichBrowse(label: String, items: List<MediaSummary>) {
        if (items.isEmpty()) return
        val byRef = items.associateBy { MediaRef(it.mediaType, it.mediaId) }
        val values = runCatchingCancellable { resolve(byRef.keys.toList()) }.getOrDefault(emptyMap())
        // One transaction → a single Room invalidation instead of one per updated row.
        transactionRunner.run {
            values.forEach { (ref, value) ->
                // A null only means "no IMDb source answered now": never touch the row, so an
                // existing snapshot is never wiped.
                if (value == null) return@forEach
                runCatchingCancellable {
                    ratingsDao.updateBrowseRating(
                        label = label,
                        mediaId = ref.mediaId,
                        mediaType = ref.mediaType,
                        rating = value.value,
                        votes = value.votes,
                        source = value.source.raw,
                    )
                }
            }
        }
    }

    override suspend fun resolveBrowse(items: List<MediaSummary>): Map<MediaRef, RatingValue?> {
        if (items.isEmpty()) return emptyMap()
        val refs = items.map { MediaRef(it.mediaType, it.mediaId) }
        // Best-effort: a failed chain must never fail the caller's page insert.
        return runCatchingCancellable { resolve(refs) }.getOrDefault(emptyMap())
    }

    override suspend fun enrichLibrary(entries: List<LibraryEntry>) {
        val refs = entries.map { MediaRef(it.mediaType, it.mediaId) }.distinct()
        val values = runCatchingCancellable { resolve(refs) }.getOrDefault(emptyMap())
        // One transaction → a single Room invalidation instead of one per updated row.
        transactionRunner.run {
            values.forEach { (ref, value) ->
                // Never wipe a rating we already have: a null here only means "no source answered now".
                if (value == null) return@forEach
                runCatchingCancellable {
                    ratingsDao.updateUserMediaRating(
                        mediaId = ref.mediaId,
                        mediaType = ref.mediaType,
                        rating = value.value,
                        source = value.source.raw,
                    )
                }
            }
        }
    }

    override suspend fun rememberTitle(
        mediaType: String,
        mediaId: Long,
        imdbId: String?,
        rating: RatingValue?,
    ) {
        val now = clock.millis()
        ratingsDao.putExternalId(
            ExternalIdEntity(mediaId = mediaId, mediaType = mediaType, imdbId = imdbId, fetchedAt = now),
        )
        if (imdbId != null && rating != null) {
            ratingsDao.putRatings(
                listOf(
                    ImdbRatingEntity(
                        imdbId = imdbId,
                        rating = rating.value,
                        votes = rating.votes,
                        source = rating.source.raw,
                        fetchedAt = now,
                    ),
                ),
            )
            runCatchingCancellable {
                ratingsDao.updateUserMediaRating(mediaId, mediaType, rating.value, rating.source.raw)
            }
        }
    }

    override suspend fun imdbIdFor(mediaType: String, mediaId: Long): String? =
        ratingsDao.externalIdOf(mediaId, mediaType)?.imdbId

    override suspend fun cachedImdbIds(items: List<MediaSummary>): Map<MediaRef, String> =
        items.mapNotNull { item ->
            val imdbId = ratingsDao.externalIdOf(item.mediaId, item.mediaType)?.imdbId
                ?: return@mapNotNull null
            MediaRef(item.mediaType, item.mediaId) to imdbId
        }.toMap()

    override suspend fun ratingFor(imdbId: String, mediaType: String?): RatingValue? {
        if (imdbId.isBlank()) return null
        val now = clock.millis()
        val fresh = versionTimestamp() ?: (now - RATING_TTL_MILLIS)
        val cached = runCatchingCancellable { ratingsDao.ratingOf(imdbId) }.getOrNull()
        return resolveOne(imdbId, mediaType, cached, fresh)
    }

    override suspend fun episodeRatings(
        showImdbId: String,
        season: Int,
        mediaId: Long?,
        expectedEpisodeCount: Int?,
    ): Map<Int, RatingValue> {
        val fresh = versionTimestamp() ?: (clock.millis() - RATING_TTL_MILLIS)
        val cached = ratingsDao.episodeRatings(showImdbId, season)
        // Fresh rows are not enough: a season the store scored before its newest episode existed
        // keeps looking fresh for the whole 7-day window, and the missing episode's score was
        // never asked for at all. The cache only counts as complete when it covers every episode
        // the season has.
        val cachedFresh = cached.isNotEmpty() &&
            cached.all { it.fetchedAt >= fresh } &&
            cached.coversEveryEpisode(mediaId, season, expectedEpisodeCount)
        val fetched = if (cachedFresh) {
            emptyList()
        } else {
            runCatchingCancellable { fetchEpisodeRatings(showImdbId, season, mediaId) }.getOrNull()
        }
        if (fetched != null && fetched.isNotEmpty()) ratingsDao.putEpisodeRatings(fetched)
        // Merge so a partial refresh never drops episodes we already had.
        return (cached + fetched.orEmpty()).toRatingMap()
    }

    /**
     * Whether the cached rows account for every episode the season's spine holds.
     *
     * The spine is the only list of episode numbers the app counts, so the stored rows are
     * complete exactly when every number in it has a row. There is no `1..N` range and no TMDB
     * fallback: a range assumes a numbering the spine may not have, and TMDB numbers episodes
     * independently of the store the scores come from.
     *
     * Before the first seal the caller's canonical count is the only claim available; when even
     * that is absent the cache is trusted rather than refetched on every open.
     */
    private suspend fun List<EpisodeRatingEntity>.coversEveryEpisode(
        mediaId: Long?,
        season: Int,
        expectedEpisodeCount: Int?,
    ): Boolean {
        val known = map { it.episode }.toSet()
        val numbers = if (mediaId == null) {
            emptyList()
        } else {
            seasonNumberingDao.numbers(mediaId, TV, season).map { it.episode }
        }
        return when {
            mediaId == null || known.isEmpty() -> true
            numbers.isEmpty() -> expectedEpisodeCount == null || known.size >= expectedEpisodeCount
            else -> numbers.all { it in known }
        }
    }

    override suspend fun cachedEpisodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue> =
        runCatchingCancellable { ratingsDao.episodeRatings(showImdbId, season) }
            .getOrDefault(emptyList())
            .toRatingMap()

    override fun enrichLibraryInBackground(entries: List<LibraryEntry>) {
        if (entries.isEmpty()) return
        scope.launch { enrichLibrary(entries) }
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private suspend fun resolve(refs: List<MediaRef>): Map<MediaRef, RatingValue?> {
        val imdbIds = resolveImdbIds(refs)
        val typeById = imdbIds.entries.mapNotNull { (ref, id) -> id?.let { it to ref.mediaType } }.toMap()
        val fresh = versionTimestamp() ?: (clock.millis() - RATING_TTL_MILLIS)
        val allRatings = if (typeById.isEmpty()) emptyMap() else loadRatings(typeById, fresh)
        return refs.associateWith { ref ->
            imdbIds[ref]?.let { imdbId -> allRatings[imdbId]?.toRatingValue() }
        }
    }

    /**
     * Bulk chain: the stats store first (batched, ≤50 ids, carrying votes), then shards, then Cinemeta
     * for the ids neither has published yet, then the live proxy.
     */
    private suspend fun loadRatings(typeById: Map<String, String>, fresh: Long): Map<String, ImdbRatingEntity> {
        val knownIds = typeById.keys.toList()
        // Chunked like BrowseRepositoryImpl.cachedImdbVotesFor: a whole-library `IN (:ids)`
        // would exceed SQLite's 999-variable ceiling and Room would throw, silently
        // dropping every cached rating for large libraries.
        val cached = knownIds.chunked(MAX_LOOKUP_IDS)
            .flatMap { ratingsDao.ratingsOf(it) }
            .associateBy { it.imdbId }
        // Missing, or older than the published version.json timestamp.
        val stale = knownIds.filter { (cached[it]?.fetchedAt ?: 0L) < fresh }
        val fromDb = fetchDbRatings(stale)
        // An id the store answered (scored or authoritatively unscored) never reaches the chain; a
        // failed/skipped batch leaves every id in play and the chain runs exactly as before.
        val afterDb = stale.filterNot { it in fromDb.rated || it in fromDb.empty }
        val fromShards = if (afterDb.isEmpty()) emptyList() else fetchShardRatings(afterDb)
        val byShard = fromShards.associateBy { it.imdbId }
        val afterShards = afterDb.filterNot { it in byShard }
        // Cinemeta is keyless and cheap; it covers brand-new titles the shards have not published yet.
        val fromCinemeta = afterShards.mapParallel(MAX_CINEMETA_CONCURRENCY) { id ->
            fetchCinemetaRating(id, typeById[id])
        }.filterNotNull()
        val byCinemeta = fromCinemeta.associateBy { it.imdbId }
        val afterCinemeta = afterShards.filterNot { it in byCinemeta }
        val fromLive = afterCinemeta.mapParallel(MAX_LIVE_CONCURRENCY) { fetchLiveRating(it) }.filterNotNull()
        val byLive = fromLive.associateBy { it.imdbId }
        val fetched = fromShards + fromCinemeta + fromLive
        if (fetched.isNotEmpty()) ratingsDao.putRatings(fetched)
        return cached + fromDb.rated + byShard + byCinemeta + byLive
    }

    /**
     * Individual chain: the stats store first, then the folder and Cinemeta probed concurrently — the
     * folder wins on accuracy (it is the authoritative daily IMDb snapshot, while Cinemeta drifts by up
     * to ±1.1 and carries no votes). Cinemeta still covers brand-new titles the folder has not
     * published, and only when both miss does the live proxy get a turn. A fresh cache entry
     * that already carries a *known* vote count is complete and short-circuits the chain; an entry with
     * `votes == 0` (a legacy snapshot written before zero was treated as unknown) is re-resolved, which
     * overwrites it. A `null` IMDb block from the store is authoritative and keeps the chain untouched.
     */
    private suspend fun resolveOne(
        imdbId: String,
        mediaType: String?,
        cached: ImdbRatingEntity?,
        fresh: Long,
    ): RatingValue? {
        if (cached != null && cached.votes.knownVotes() != null && cached.fetchedAt >= fresh) {
            return cached.toRatingValue()
        }
        val fromDb = fetchDbRating(imdbId, mediaType)
        val dbHit = fromDb.entity
        val fetched = when {
            dbHit != null -> dbHit
            // The store knows the title but holds no IMDb score: keep what we have, never probe the chain.
            fromDb.empty -> null
            else -> fetchChainRating(imdbId, mediaType)
        }
        if (fetched != null) runCatchingCancellable { ratingsDao.putRatings(listOf(fetched)) }
        return (fetched ?: cached)?.toRatingValue()
    }

    /** The legacy folder ∘ Cinemeta ∘ live chain used when the stats store cannot answer. */
    private suspend fun fetchChainRating(imdbId: String, mediaType: String?): ImdbRatingEntity? {
        // Both probes run concurrently: the winner is decided by accuracy, not by arrival order.
        val (shard, cinemeta) = coroutineScope {
            val folder = async {
                runCatchingCancellable { fetchShardRatings(listOf(imdbId)) }.getOrNull()?.firstOrNull()
            }
            val meta = async { fetchCinemetaRating(imdbId, mediaType) }
            folder.await() to meta.await()
        }
        return shard ?: cinemeta ?: fetchLiveRating(imdbId)
    }

    private suspend fun resolveImdbIds(refs: List<MediaRef>): Map<MediaRef, String?> {
        val resolved = mutableMapOf<MediaRef, String?>()
        val missing = mutableListOf<MediaRef>()
        val now = clock.millis()
        refs.forEach { ref ->
            val cached = ratingsDao.externalIdOf(ref.mediaId, ref.mediaType)
            when {
                cached?.imdbId != null -> resolved[ref] = cached.imdbId
                // A miss is cached too, but only briefly: TMDB may add the imdb_id later.
                cached != null && now - cached.fetchedAt < NEGATIVE_ID_TTL_MILLIS -> resolved[ref] = null
                else -> missing += ref
            }
        }
        val fetched = missing.mapParallel(MAX_ID_CONCURRENCY) { ref ->
            ref to runCatchingCancellable {
                tmdbApi.externalIds(ref.mediaType, ref.mediaId).imdbId?.takeIf { it.isNotBlank() }
            }
        }
        transactionRunner.run {
            fetched.forEach { (ref, result) ->
                // Only a successful answer may be cached — including a successful "no imdb id",
                // which is a real negative worth caching briefly. A failed call (network down)
                // must leave no row behind, or the 24h negative TTL would suppress the retry
                // long after the network came back.
                if (result.isSuccess) {
                    val imdbId = result.getOrNull()
                    ratingsDao.putExternalId(
                        ExternalIdEntity(ref.mediaId, ref.mediaType, imdbId, now),
                    )
                    resolved[ref] = imdbId
                } else {
                    resolved[ref] = null
                }
            }
        }
        return resolved
    }

    private suspend fun fetchShardRatings(imdbIds: List<String>): List<ImdbRatingEntity> {
        if (imdbIds.isEmpty()) return emptyList()
        val now = clock.millis()
        val byShard = imdbIds.filter { it.isNotBlank() }.groupBy { shardName(it) }
        // Each shard yields its own list, then we flatten — no shared mutable state across coroutines.
        return byShard.entries.mapParallel(MAX_SHARD_CONCURRENCY) { (shard, ids) ->
            val data = loadShard(shard) ?: return@mapParallel emptyList()
            ids.mapNotNull { id ->
                val entry = data[id] ?: return@mapNotNull null
                val rating = entry.getOrNull(0) ?: return@mapNotNull null
                ImdbRatingEntity(
                    imdbId = id,
                    rating = rating,
                    votes = entry.getOrNull(1)?.toInt().knownVotes(),
                    source = RatingSource.IMDB.raw,
                    fetchedAt = now,
                )
            }
        }.flatten()
    }

    private suspend fun loadShard(shard: String): Map<String, List<Double>>? {
        val cached = shardMutex.withLock { shardMemory[shard] }
        return cached ?: downloadShard(shard)
    }

    private suspend fun downloadShard(shard: String): Map<String, List<Double>>? {
        val data = runCatchingCancellable { shardApi.shard(shard) }.getOrNull() ?: return null
        shardMutex.withLock { shardMemory[shard] = data }
        return data
    }

    // ── Stats store (`/api/db/v1`) — the first source ─────────────────────────

    /**
     * Batched stats-store lookup. Every id is answered either by a row that carries an IMDb score
     * (written to Room and returned) or by `stats.imdb == null`, which is authoritative: the store
     * knows the title but has not scored it, so the id is reported in [DbBatch.empty] and must not be
     * retried against the legacy chain. A batch that throws (network, timeout, malformed body) or an
     * id the store omitted leaves the id untouched and the chain runs for it exactly as before.
     */
    private suspend fun fetchDbRatings(imdbIds: List<String>): DbBatch {
        val valid = imdbIds.filter { TITLE_ID.matches(it) }
        if (valid.isEmpty()) return DbBatch()
        val now = clock.millis()
        val rated = mutableMapOf<String, ImdbRatingEntity>()
        val empty = mutableSetOf<String>()
        // D1 latency dominates a cold library; independent 50-id chunks run concurrently instead
        // of one after another (order does not matter — each result is keyed by its id).
        valid.chunked(MAX_DB_BATCH)
            .mapParallel(MAX_DB_BATCH_CONCURRENCY) { batch ->
                runCatchingCancellable { dbApi.titles(batch.joinToString(",")) }
                    .getOrNull()
                    ?.let { batch to it }
            }
            .filterNotNull()
            .forEach { (batch, response) ->
                for (item in response.results) {
                    val id = item.id
                    if (id.isEmpty() || id !in batch) continue
                    val imdb = item.stats?.imdb
                    val rating = imdb?.rating
                    if (imdb != null && rating != null) {
                        rated[id] = dbEntity(id, rating, imdb.votes, item.ttl, now)
                    } else {
                        empty += id
                    }
                }
            }
        if (rated.isNotEmpty()) runCatchingCancellable { ratingsDao.putRatings(rated.values.toList()) }
        return DbBatch(rated, empty)
    }

    /**
     * Single-title stats-store lookup for the details path. A response with no IMDb score sets
     * [DbOne.empty] so the caller stops instead of probing the chain; anything else — a malformed or
     * failed request, or an invalid id — leaves both fields unset and the chain runs untouched.
     */
    private suspend fun fetchDbRating(imdbId: String, mediaType: String?): DbOne {
        val item = if (TITLE_ID.matches(imdbId)) {
            runCatchingCancellable { dbApi.title(imdbId, dbKind(mediaType), null) }.getOrNull()
        } else {
            null
        }
        val rating = item?.stats?.imdb?.rating
        return when {
            item == null -> DbOne()
            rating == null -> DbOne(empty = true)
            else -> DbOne(entity = dbEntity(imdbId, rating, item.stats?.imdb?.votes, item.ttl, clock.millis()))
        }
    }

    /**
     * Writes a stats-store row so it expires in the app exactly when the store's `ttl` runs out: the
     * cache treats a row as fresh while it is younger than [RATING_TTL_MILLIS], so back-dating
     * `fetchedAt` by `RATING_TTL − min(ttl, RATING_TTL)` makes the row valid for `min(ttl, ceiling)`
     * seconds (e.g. `ttl = 1800` is re-asked after 30 minutes, not seven days). A missing `ttl` falls
     * back to the app ceiling; a longer one is capped at it.
     */
    private fun dbFetchedAt(ttlSeconds: Long?, now: Long): Long {
        val ttlMillis = (ttlSeconds ?: (RATING_TTL_MILLIS / 1000)).coerceIn(0L, RATING_TTL_MILLIS / 1000) * 1000L
        return now - (RATING_TTL_MILLIS - ttlMillis)
    }

    private fun dbEntity(
        imdbId: String,
        rating: Double,
        votes: Int?,
        ttl: Long?,
        now: Long,
    ): ImdbRatingEntity = ImdbRatingEntity(
        imdbId = imdbId,
        rating = rating,
        votes = votes.knownVotes(),
        source = RatingSource.IMDB.raw,
        fetchedAt = dbFetchedAt(ttl, now),
    )

    /** The store's `kind` vocabulary (`movie`/`series`); unknown types are left for the server to infer. */
    private fun dbKind(mediaType: String?): String? = when (mediaType) {
        SERIES_MEDIA_TYPE -> CINEMETA_SERIES
        CINEMETA_MOVIE -> CINEMETA_MOVIE
        else -> null
    }

    /** The bulk store answer: scored rows ready for the cache and ids the store marked unscored. */
    private data class DbBatch(
        val rated: Map<String, ImdbRatingEntity> = emptyMap(),
        val empty: Set<String> = emptySet(),
    )

    /** The single-title store answer: an optional scored row and the "known but unscored" flag. */
    private data class DbOne(val entity: ImdbRatingEntity? = null, val empty: Boolean = false)

    /**
     * Cinemeta's `meta.imdbRating` — real IMDb data for movies/series, keyless and cheap. It carries
     * no vote count, so the stats store and the shards stay the preferred bulk sources.
     */
    private suspend fun fetchCinemetaRating(imdbId: String, mediaType: String?): ImdbRatingEntity? {
        val rating = cinemetaKinds(mediaType).firstNotNullOfOrNull { kind ->
            runCatchingCancellable { cinemetaApi.meta(kind, imdbId).meta?.imdbRating?.toDoubleOrNull() }.getOrNull()
        } ?: return null
        return ImdbRatingEntity(
            imdbId = imdbId,
            rating = rating,
            votes = null,
            source = RatingSource.IMDB.raw,
            fetchedAt = clock.millis(),
        )
    }

    /** `movie`/`tv` → Cinemeta's `movie`/`series`; an unknown type probes both. */
    private fun cinemetaKinds(mediaType: String?): List<String> = when (mediaType) {
        null -> CINEMETA_KINDS
        SERIES_MEDIA_TYPE, CINEMETA_SERIES -> listOf(CINEMETA_SERIES)
        else -> listOf(CINEMETA_MOVIE)
    }

    /**
     * The second IMDb source: the live proxy (`/api/imdb-rating`), which scrapes IMDb server-side.
     * Best-effort — a failure simply yields no rating.
     *
     * Every source behind the proxy is IMDb-derived data (the badge stays solely "IMDb"), and a
     * source we do not recognise is still treated as IMDb rather than propagated, so no server label
     * can ever break the source distinction.
     */
    private suspend fun fetchLiveRating(imdbId: String): ImdbRatingEntity? = runCatchingCancellable {
        imdbRatingApi.rating(imdbId)
    }.getOrNull()?.let { response ->
        val rating = response.rating ?: return@let null
        ImdbRatingEntity(
            imdbId = imdbId,
            rating = rating,
            votes = response.votes.knownVotes(),
            source = RatingSource.IMDB.raw,
            fetchedAt = clock.millis(),
        )
    }

    /**
     * A vote count of `0` means "unknown", not "zero votes": Cinemeta — and the proxy whenever it
     * falls through to it — carries no vote count at all and reports a literal `0`. Storing that as a
     * real count would both show "0 votes" and short-circuit the "a complete rating has votes" check
     * in [resolveOne], permanently blocking the folder from attaching the true count later.
     */
    private fun Int?.knownVotes(): Int? = this?.takeIf { it > 0 }

    /** [versionTimestamp] is cached for [VERSION_TTL_MILLIS]; the shards themselves update daily. */
    private suspend fun versionTimestamp(): Long? {
        val now = clock.millis()
        val fresh = cachedVersion?.takeIf { now - cachedVersionAt in 0 until VERSION_TTL_MILLIS }
        // A failure is cached too, for a shorter window: the answer is only used to date the shards,
        // so re-asking a host that just refused is pure load.
        return when {
            fresh != null -> fresh
            now - versionAttemptedAt in 0 until VERSION_RETRY_MILLIS -> cachedVersion
            else -> refreshVersion(now)
        }
    }

    private suspend fun refreshVersion(now: Long): Long? {
        versionAttemptedAt = now
        val value = runCatchingCancellable { shardApi.version().updated }.getOrNull() ?: return cachedVersion
        cachedVersion = value
        cachedVersionAt = now
        return value
    }

    /**
     * Per-episode IMDb ratings for one season.
     *
     * The stats store's season endpoint (`/api/db/v1/season`) is tried first: it answers the whole
     * season in one request, already carrying IMDb scores and votes. Every episode the store
     * answered becomes a cached row, and the published `ttl` — per episode, else the season-wide
     * value — is honoured exactly like the batched titles path. An episode with `stats.imdb == null`
     * keeps its row and id (no score), so the live sources can still be asked about it. Any
     * exception, an invalid answer or a season with no episodes drops through to
     * [fetchLegacyEpisodeRatings] unchanged.
     *
     * The legacy chain: the shards, keyed by the episode IMDb ids already cached on the season's
     * [EpisodeRatingEntity] rows, then the live proxy for the remainder — including the episodes
     * the store knew but had not scored yet.
     *
     * Cinemeta's `videos[]` is deliberately not consulted here: its `rating` field is TheTVDB data —
     * often the literal `"0"` for a whole season, never IMDb — and the Cinemeta DTO does not map that
     * field at all. An episode's IMDb id, the only key the shards understand, comes from the stats
     * store's season endpoint; an episode without a cached id is left for a later refresh.
     */
    private suspend fun fetchEpisodeRatings(
        showImdbId: String,
        season: Int,
        mediaId: Long?,
    ): List<EpisodeRatingEntity> {
        val stored = fetchDbEpisodeRatings(showImdbId, season)
        return if (stored == null) {
            // The store's season index is the only path that normally discovers episode ids, and it
            // answers `count: 0` for a large share of the catalogue. Without this bridge the legacy
            // chain has no id to look up and the season stays blank forever.
            if (mediaId != null) ensureEpisodeImdbIds(mediaId, showImdbId, season)
            fetchLegacyEpisodeRatings(showImdbId, season)
        } else {
            fillUnscoredFromLive(showImdbId, season, stored)
        }
    }

    /**
     * The store publishes a new episode's id before IMDb's dataset carries its score: it answers
     * `awaiting_votes` with `stats.imdb: null` for days after the episode airs. The id is still the
     * key every other source understands, so keep it and let the live pass answer for exactly the
     * episodes the store could not score — dropping them (the old behaviour) left no row at all, so
     * nothing was ever asked about them again.
     */
    private suspend fun fillUnscoredFromLive(
        showImdbId: String,
        season: Int,
        stored: List<EpisodeRatingEntity>,
    ): List<EpisodeRatingEntity> {
        val known = ratingsDao.episodeRatings(showImdbId, season).associateBy { it.episode }
        val merged = stored.map { row ->
            if (row.rating == null) row.copy(rating = known[row.episode]?.rating) else row
        }
        // Only rows whose whole record changed are written. `putEpisodeRatings` is an upsert, so
        // skipping the identical ones is invisible — while rewriting all of them on every open
        // invalidated the season for nothing. The whole entity is compared on purpose: a row whose
        // `imdbId` changed is a row that changed, and that id is the key the shard lookup needs.
        val changed = merged.filter { known[it.episode] != it }
        if (changed.isNotEmpty()) ratingsDao.putEpisodeRatings(changed)
        val unscored = merged.filter { it.rating == null }
        if (unscored.isEmpty()) return merged
        // The details screen bounds this call, and a nine-episode season of new rows needs more
        // than that budget at once: resolve small groups and write each before asking the next, so
        // a timeout keeps what was already answered instead of discarding the whole pass.
        val resolved = unscored.chunked(UNSCORED_CHUNK).flatMap { chunk ->
            resolveChunk(chunk)
        }.associateBy { it.episode }
        return merged.map { resolved[it.episode] ?: it }
    }

    /** Shard first, then the live proxy for a group of blank episodes; writes what it found. */
    private suspend fun resolveChunk(chunk: List<EpisodeRatingEntity>): List<EpisodeRatingEntity> {
        val ids = chunk.mapNotNull { it.imdbId }.distinct()
        if (ids.isEmpty()) return emptyList()
        val fromShard = runCatchingCancellable { fetchShardRatings(ids) }.getOrDefault(emptyList())
            .associateBy { it.imdbId }
        val live = ids.filter { it !in fromShard }
            .mapParallel(MAX_LIVE_CONCURRENCY) { fetchLiveRating(it) }
            .filterNotNull()
            .associateBy { it.imdbId }
        val answers = fromShard + live
        val rows = chunk.mapNotNull { row ->
            answers[row.imdbId]?.let { answer -> row.copy(rating = answer.rating, fetchedAt = answer.fetchedAt) }
        }
        if (rows.isNotEmpty()) ratingsDao.putEpisodeRatings(rows)
        return rows
    }

    /**
     * Discovers a season's episode IMDb ids through TMDB and stores them on the season's rows.
     *
     * Only episodes whose id is not cached yet are asked for, one small request each
     * ([MAX_EPISODE_ID_CONCURRENCY] at a time); once written the ids never need asking again. The
     * write is a merge, never a replace: an episode that already holds a rating keeps it, because
     * "we learned the id" must not mean "we forgot the score".
     */
    private suspend fun ensureEpisodeImdbIds(
        mediaId: Long,
        showImdbId: String,
        season: Int,
    ) {
        val existing = runCatchingCancellable { ratingsDao.episodeRatings(showImdbId, season) }
            .getOrDefault(emptyList())
            .associateBy { it.episode }
        val episodes = runCatchingCancellable { tmdbApi.season(mediaId, season).episodes }
            .getOrNull()
            .orEmpty()
        // Only the spine's numbers: TMDB may list episodes the store does not count (specials,
        // split episodes), and an id learned for one of those would cache a row no counter has.
        val spine = seasonNumberingDao.numbers(mediaId, TV, season).mapTo(HashSet()) { it.episode }
        val missing = episodes
            .map { it.episodeNumber }
            .filter { it > 0 && (spine.isEmpty() || it in spine) && existing[it]?.imdbId.isNullOrBlank() }
            .distinct()
        if (missing.isEmpty()) return
        // ANIME_SUPPORT Card 6: a 100+ episode season must not fire one request per episode at
        // first open. Discovery is bounded to a declared ceiling per pass — the first missing
        // episodes — and the permanent cache means later opens continue where this one stopped.
        val discovered = missing.take(MAX_EPISODE_ID_DISCOVERY_PER_OPEN)
            .mapParallel(MAX_EPISODE_ID_CONCURRENCY) { episode ->
                val imdbId = runCatchingCancellable { tmdbApi.episodeExternalIds(mediaId, season, episode) }
                    .getOrNull()
                    ?.imdbId
                    ?.takeIf { TITLE_ID.matches(it) }
                episode to imdbId
            }
            .filter { it.second != null }
        if (discovered.isEmpty()) return
        ratingsDao.putEpisodeRatings(
            discovered.map { (episode, imdbId) ->
                val previous = existing[episode]
                EpisodeRatingEntity(
                    showImdbId = showImdbId,
                    season = season,
                    episode = episode,
                    imdbId = imdbId,
                    rating = previous?.rating,
                    fetchedAt = previous?.fetchedAt ?: 0L,
                )
            },
        )
    }

    /**
     * The season endpoint of the stats store. A scored episode is written with the published `ttl`
     * honoured via [dbFetchedAt] (per episode, else the season-wide value, else the app ceiling); an
     * episode the store has not scored yet is skipped. `null` means the store could not answer — a
     * failed or malformed request, an invalid series id, or a season with no episodes — and the caller
     * runs the legacy chain.
     */
    private suspend fun fetchDbEpisodeRatings(
        showImdbId: String,
        season: Int,
    ): List<EpisodeRatingEntity>? {
        val response = if (TITLE_ID.matches(showImdbId)) {
            // The store answers in well under a second; a slow one is a miss, not a reason to hold
            // the season behind it. The bridge below runs outside this budget.
            runCatchingCancellable {
                withTimeoutOrNull(STORE_SEASON_TIMEOUT_MS) { dbApi.season(showImdbId, season) }
            }.getOrNull()
        } else {
            null
        }
        if (response == null || response.episodes.isEmpty()) return null
        val now = clock.millis()
        val rows = response.episodes.mapNotNull { episode ->
            val number = episode.episode ?: return@mapNotNull null
            val imdbId = episode.id?.takeIf { TITLE_ID.matches(it) }
            val rating = episode.stats?.imdb?.rating
            // An episode the store knows but has not scored yet still carries the IMDb id the
            // live sources need; keeping it (with a null score) is what lets a later pass answer.
            if (imdbId == null && rating == null) return@mapNotNull null
            EpisodeRatingEntity(
                showImdbId = showImdbId,
                season = season,
                episode = number,
                imdbId = imdbId,
                rating = rating,
                fetchedAt = dbFetchedAt(episode.ttl ?: response.ttl, now),
            )
        }
        // A season whose episodes are all unscored is still a miss. Returning an empty list here
        // would end the chain and leave the rows blank, instead of letting the fallback try.
        return rows.ifEmpty { null }
    }

    /**
     * The legacy shards + live-proxy chain, the season store's fallback.
     *
     * It can only refresh episodes whose IMDb id is already cached on an [EpisodeRatingEntity] row
     * (the stats store's season endpoint or [ensureEpisodeImdbIds] discovers those ids); episodes
     * without one are skipped and left for a later refresh.
     */
    private suspend fun fetchLegacyEpisodeRatings(
        showImdbId: String,
        season: Int,
        episodes: Set<Int>? = null,
    ): List<EpisodeRatingEntity> {
        val known = ratingsDao.episodeRatings(showImdbId, season)
            .filter { !it.imdbId.isNullOrBlank() && (episodes == null || it.episode in episodes) }
        val now = clock.millis()
        val shardValues = if (known.isEmpty()) {
            emptyMap()
        } else {
            fetchShardRatings(known.mapNotNull { it.imdbId }).associateBy { it.imdbId }
        }
        val resolved = known.mapNotNull { entity ->
            val imdbId = entity.imdbId ?: return@mapNotNull null
            val rating = shardValues[imdbId]?.rating ?: return@mapNotNull null
            entity.copy(rating = rating, fetchedAt = now)
        }
        // Last IMDb source for episodes the folder could not answer.
        val answered = resolved.mapNotNull { it.imdbId }.toSet()
        val unresolved = known.filter { it.imdbId !in answered }
        if (unresolved.isEmpty()) return resolved
        val live = unresolved.mapNotNull { it.imdbId }
            .mapParallel(MAX_LIVE_CONCURRENCY) { fetchLiveRating(it) }
            .filterNotNull()
            .associateBy { it.imdbId }
        return resolved + unresolved.mapNotNull { entity ->
            val imdbId = entity.imdbId ?: return@mapNotNull null
            val liveEntity = live[imdbId] ?: return@mapNotNull null
            entity.copy(rating = liveEntity.rating, fetchedAt = liveEntity.fetchedAt)
        }
    }

    private fun List<EpisodeRatingEntity>.toRatingMap(): Map<Int, RatingValue> = mapNotNull { entity ->
        val value = entity.rating ?: return@mapNotNull null
        entity.episode to RatingValue(value, null, RatingSource.IMDB)
    }.toMap()

    private fun ImdbRatingEntity.toRatingValue(): RatingValue =
        RatingValue(rating, votes, RatingSource.IMDB)

    private companion object {
        const val TV = "tv"
        const val MAX_ID_CONCURRENCY = 3
        const val MAX_SHARD_CONCURRENCY = 2

        /** Cinemeta publishes no rate limit, but keep the fan-out polite. */
        const val MAX_CINEMETA_CONCURRENCY = 3

        /** Blank episodes resolved per group; each group is written before the next is asked. */
        const val UNSCORED_CHUNK = 3

        /** Live proxy calls are uncached server-side, so keep the fan-out gentle. */
        const val MAX_LIVE_CONCURRENCY = 6

        /** Episode-id bridge requests in flight at once (one small TMDB call per episode). */
        const val MAX_EPISODE_ID_CONCURRENCY = 6

        /** Episode-id discoveries per season open (Card 6 ceiling; cached ids never re-ask). */
        const val MAX_EPISODE_ID_DISCOVERY_PER_OPEN = 24

        /** The store's season endpoint answers in well under a second; a slow one is a miss. */
        const val STORE_SEASON_TIMEOUT_MS = 5_000L

        /** Keep at most three decoded shards in memory (each holds thousands of ids). */
        const val MAX_SHARDS_IN_MEMORY = 3

        /** `version.json` is re-read at most this often; the shards themselves update daily. */
        const val VERSION_TTL_MILLIS = 6L * 60 * 60 * 1000

        /**
         * How long a *failed* `version.json` lookup is trusted. Long enough that an unreachable
         * host costs one request per window instead of one per rating, short enough that ratings
         * come back on their own once it answers again.
         */
        const val VERSION_RETRY_MILLIS = 15L * 60 * 1000

        /** How long a failed TMDB→IMDb lookup is trusted before it is asked again. */
        const val NEGATIVE_ID_TTL_MILLIS = 24L * 60 * 60 * 1000

        const val RATING_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

        /** The stats store accepts at most fifty ids per `/titles` request. */
        const val MAX_DB_BATCH = 50

        /** Cap on in-flight `/titles` chunks; keeps burst pressure gentle while hiding latency. */
        const val MAX_DB_BATCH_CONCURRENCY = 4

        /** Keeps every local `IN (:ids)` lookup well under SQLite's 999-variable ceiling. */
        const val MAX_LOOKUP_IDS = 500

        /** Valid IMDb title ids the store accepts: `tt` followed by at least five digits. */
        val TITLE_ID = Regex("tt\\d{5,}")

        /** TMDB uses `tv` for series; Cinemeta spells it `series`. */
        const val SERIES_MEDIA_TYPE = "tv"
        const val CINEMETA_MOVIE = "movie"
        const val CINEMETA_SERIES = "series"
        val CINEMETA_KINDS = listOf(CINEMETA_MOVIE, CINEMETA_SERIES)
    }
}

/** `tt0111161` → `"61"` (the shard holding every id with that numeric suffix). */
internal fun shardName(imdbId: String): String =
    imdbId.filter { it.isDigit() }.takeLast(2).padStart(2, '0')
