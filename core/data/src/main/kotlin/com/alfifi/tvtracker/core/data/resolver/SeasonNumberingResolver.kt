package com.alfifi.tvtracker.core.data.resolver

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.DbSeasonResponse
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Where a season's spine came from. */
enum class SpineSource {
    /** The IMDb statistics store (`db/v1/season`). */
    STORE,

    /** The explicit TMDB fallback, when the store has nothing usable. */
    CATALOG,
}

/**
 * How far the spine may be trusted positionally.
 *
 * [ANCHORED] means the first/last (and, when the counts differ, three more) episodes were checked
 * against TMDB's own external ids and agree with the store's ids for the same numbers. [UNVERIFIED]
 * means at least one anchor failed or there was no id to compare: the numbers are still the spine,
 * but no TMDB metadata is attached to them, because a positional match by count alone would be a
 * guess.
 */
enum class SpineAlignment { ANCHORED, UNVERIFIED }

/**
 * One season's numbering: the numbers themselves, the TMDB metadata attached to each (or null),
 * where the numbers came from, and whether their positions are proven.
 */
data class SeasonSpine(
    val numbers: List<Int>,
    val metadata: Map<Int, EpisodeItem?>,
    val source: SpineSource,
    val alignment: SpineAlignment,
)

/**
 * The single builder of a season's episode numbering.
 *
 * The spine is the set of episode numbers the app counts and completes against; it comes from the
 * IMDb statistics store, the same source as the episode scores, so a score and a row can never
 * disagree about which episode they describe. TMDB supplies metadata and is only an explicit
 * fallback for the numbers.
 *
 * Order of resolution:
 * 1. a valid seal in `season_numbering` → no network at all;
 * 2. the store's season answer (single-flight per `(imdbId, season)`);
 * 3. the TMDB listing as the explicit catalog fallback.
 *
 * A seal is never eternal: every written seal carries a `recheckAt`, and an empty or zero-count
 * answer is sealed for a short window only, so the next visit asks again.
 */
@Singleton
@Suppress("TooManyFunctions") // one small step per source and per seal field.
class SeasonNumberingResolver @Inject constructor(
    private val dbApi: DbApi,
    private val tmdbApi: TmdbApi,
    private val ratingsRepository: RatingsRepository,
    private val numberingDao: SeasonNumberingDao,
    private val transactionRunner: TransactionRunner,
) {

    /** In-flight store requests, so two callers of the same season share one network call. */
    private val flightsMutex = Mutex()
    private val flights = mutableMapOf<String, Deferred<DbSeasonResponse?>>()

    /**
     * Resolves [season] of [mediaId].
     *
     * [listing] is the TMDB season listing when the caller already holds it (the details cache is
     * the usual source): passing it keeps a sealed season at zero requests. When it is null the
     * listing is fetched only if metadata is actually needed.
     */
    @Suppress("LongMethod", "CyclomaticComplexMethod", "ReturnCount")
    suspend fun season(
        mediaId: Long,
        mediaType: String,
        season: Int,
        listing: List<EpisodeItem>? = null,
    ): SeasonSpine {
        // Specials (season 0) are outside the spine: they may still be listed and drawn, but they
        // are never sealed into `episode_numbers`, so no counter or completion ever counts them.
        if (season < 1) {
            // Specials are outside the spine, so they are never sealed; their own listing numbers
            // (TMDB's) are all we have, and inventing an ordinal range here would rename them.
            val ordered = (listing ?: fetchListing(mediaId, season)).sortedBy { it.episodeNumber }
            return SeasonSpine(
                numbers = ordered.map { it.episodeNumber },
                metadata = ordered.associateBy { it.episodeNumber },
                source = SpineSource.CATALOG,
                alignment = if (ordered.isEmpty()) SpineAlignment.UNVERIFIED else SpineAlignment.ANCHORED,
            )
        }
        val now = System.currentTimeMillis()
        val imdbId = ratingsRepository.imdbIdFor(mediaType, mediaId)
        val seal = numberingDao.seal(mediaId, mediaType, season)
        if (seal != null && seal.isValid(now)) {
            val numbers = numberingDao.numbers(mediaId, mediaType, season).map { it.episode }
            if (numbers.isNotEmpty()) {
                val alignment = seal.alignment.toAlignment()
                val metadata = if (alignment == SpineAlignment.ANCHORED) {
                    attachMetadata(numbers, listing ?: fetchListing(mediaId, season))
                } else {
                    numbers.associateWith<Int, EpisodeItem?> { null }
                }
                return SeasonSpine(
                    numbers = numbers,
                    metadata = metadata,
                    source = seal.source.toSource(),
                    alignment = alignment,
                )
            }
        }
        val store = if (imdbId.isNullOrBlank()) null else storeSeason(imdbId, season)
        val storeNumbers = store?.validNumbers(season)
        if (store != null && storeNumbers != null) {
            // The listing is needed to know which numbers TMDB can even answer for: anchoring on
            // a number only the store has would fail every time it counts one episode more.
            val catalog = listing ?: fetchListing(mediaId, season)
            val alignment = anchorAlignment(mediaId, season, storeNumbers, store, catalog)
            val metadata = if (alignment == SpineAlignment.ANCHORED) {
                attachMetadata(storeNumbers, catalog)
            } else {
                storeNumbers.associateWith { null }
            }
            val digest = digest(storeNumbers) { number ->
                store.episodes.firstOrNull { it.episode == number }?.id
            }
            seal(
                mediaId = mediaId,
                mediaType = mediaType,
                season = season,
                imdbId = imdbId,
                numbers = storeNumbers,
                source = SpineSource.STORE,
                alignment = alignment,
                digest = digest,
                ttlMillis = store.ttl.secondsOr(MAX_STORE_TTL_SECONDS),
            )
            return SeasonSpine(storeNumbers, metadata, SpineSource.STORE, alignment)
        }
        // No usable store answer. The catalog is an explicit fallback, never an eternal claim:
        // it keeps TMDB's own numbers (they may skip one) and is sealed for a day only.
        val episodes = listing ?: fetchListing(mediaId, season)
        val ordered = episodes.sortedBy { it.episodeNumber }
        val catalogNumbers = ordered.map { it.episodeNumber }.distinct().sorted()
        val metadata = ordered.associateBy { it.episodeNumber }
        seal(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            imdbId = imdbId,
            numbers = catalogNumbers,
            source = SpineSource.CATALOG,
            alignment = if (ordered.isEmpty()) SpineAlignment.UNVERIFIED else SpineAlignment.ANCHORED,
            digest = digest(catalogNumbers) { number -> metadata[number]?.episodeId },
            ttlMillis = CATALOG_TTL_MILLIS,
        )
        return SeasonSpine(
            numbers = catalogNumbers,
            metadata = if (metadata.isEmpty()) emptyMap() else metadata,
            source = SpineSource.CATALOG,
            alignment = if (ordered.isEmpty()) SpineAlignment.UNVERIFIED else SpineAlignment.ANCHORED,
        )
    }

    /** The seal of a season, or null when it was never resolved; counters read this, not guesses. */
    suspend fun sealOf(mediaId: Long, mediaType: String, season: Int): SeasonNumberingEntity? =
        numberingDao.seal(mediaId, mediaType, season)

    /** The sealed count of a season, or null before anything was resolved. */
    suspend fun sealedCount(mediaId: Long, mediaType: String, season: Int): Int? =
        numberingDao.seal(mediaId, mediaType, season)?.takeIf { it.sealedAt != null }?.count

    // ── Internals ─────────────────────────────────────────────────────────────

    private suspend fun storeSeason(imdbId: String, season: Int): DbSeasonResponse? = coroutineScope {
        val key = "$imdbId|$season"
        val flight = flightsMutex.withLock {
            flights[key] ?: async {
                val answer = runCatching { dbApi.season(imdbId, season) }.getOrNull()
                flightsMutex.withLock { flights.remove(key) }
                answer
            }.also { flights[key] = it }
        }
        flight.await()
    }

    private suspend fun fetchListing(mediaId: Long, season: Int): List<EpisodeItem> =
        runCatching { tmdbApi.season(mediaId, season).episodes }
            .getOrDefault(emptyList())
            .map { episode ->
                EpisodeItem(
                    episodeId = episode.id.takeIf { it > 0 },
                    seasonNumber = episode.seasonNumber,
                    episodeNumber = episode.episodeNumber,
                    name = episode.name,
                    overview = episode.overview,
                    stillPath = episode.stillPath,
                    airDate = episode.airDate,
                    runtime = episode.runtime,
                )
            }

    @Suppress("ReturnCount") // one early exit per unusable input, then the verdict.
    private suspend fun anchorAlignment(
        mediaId: Long,
        season: Int,
        numbers: List<Int>,
        store: DbSeasonResponse,
        catalog: List<EpisodeItem>,
    ): SpineAlignment {
        if (numbers.isEmpty()) return SpineAlignment.UNVERIFIED
        val ids = store.episodes.associate { it.episode to it.id }
        // Anchors are chosen among numbers the listing also has: a number only the store counts
        // has no TMDB episode to compare against, and asking for it would fail every time.
        val catalogNumbers = catalog.mapTo(HashSet()) { it.episodeNumber }
        val common = numbers.filter { it in catalogNumbers }
        if (common.isEmpty()) return SpineAlignment.UNVERIFIED
        val anchors = LinkedHashSet<Int>().apply {
            add(common.first())
            add(common.last())
            if (common.size > 2 && (numbers.size != ids.size || common.size != numbers.size)) {
                add(common[common.size / 4])
                add(common[common.size / 2])
                add(common[(common.size * 3) / 4])
            }
        }
        val agreed = anchors.all { number ->
            val expected = ids[number] ?: return@all false
            val actual = runCatching { tmdbApi.episodeExternalIds(mediaId, season, number).imdbId }
                .getOrNull()
            actual != null && actual == expected
        }
        return if (agreed) SpineAlignment.ANCHORED else SpineAlignment.UNVERIFIED
    }

    /**
     * Attaches the TMDB item that carries the same number as the spine.
     *
     * A number with no TMDB counterpart stays null on purpose: the row is still real (the store
     * counted it) and is drawn by its number, never hidden.
     */
    private fun attachMetadata(
        numbers: List<Int>,
        listing: List<EpisodeItem>,
    ): Map<Int, EpisodeItem?> {
        val byNumber = listing.associateBy { it.episodeNumber }
        return numbers.associateWith { byNumber[it] }
    }

    private suspend fun seal(
        mediaId: Long,
        mediaType: String,
        season: Int,
        imdbId: String?,
        numbers: List<Int>,
        source: SpineSource,
        alignment: SpineAlignment,
        digest: String,
        ttlMillis: Long,
    ) {
        val now = System.currentTimeMillis()
        val ttl = ttlMillis.coerceIn(MIN_TTL_MILLIS, MAX_STORE_TTL_SECONDS * 1000)
        transactionRunner.run {
            numberingDao.deleteNumbers(mediaId, mediaType, season)
            if (numbers.isNotEmpty()) {
                numberingDao.upsertNumbers(
                    numbers.map { EpisodeNumberEntity(mediaId, mediaType, season, it) },
                )
            }
            numberingDao.upsertSeal(
                SeasonNumberingEntity(
                    showId = mediaId,
                    mediaType = mediaType,
                    season = season,
                    showImdbId = imdbId,
                    source = source.name.lowercase(),
                    count = numbers.size,
                    state = SEALED,
                    digest = digest,
                    alignment = if (alignment == SpineAlignment.ANCHORED) 1 else 0,
                    sealedAt = now,
                    recheckAt = now + ttl,
                ),
            )
        }
    }

    @Suppress("ReturnCount")
    private fun DbSeasonResponse.validNumbers(season: Int): List<Int>? {
        if (season < 1) return null
        val numbers = episodes
            .filter { (it.episode ?: 0) >= 1 }
            .filter { it.id?.matches(TITLE_ID) == true }
            .mapNotNull { it.episode }
            .distinct()
            .sorted()
        // The spine is dense by definition: a gap would make «episode N» ambiguous.
        if (numbers.isEmpty() || numbers != (1..numbers.size).toList()) return null
        return numbers
    }

    private fun SeasonNumberingEntity.isValid(now: Long): Boolean {
        val due = recheckAt ?: return false
        return sealedAt != null && due > now
    }

    private fun String?.toSource(): SpineSource =
        if (this == SpineSource.CATALOG.name.lowercase()) SpineSource.CATALOG else SpineSource.STORE

    private fun Int?.toAlignment(): SpineAlignment =
        if (this == 1) SpineAlignment.ANCHORED else SpineAlignment.UNVERIFIED

    private fun Long?.secondsOr(default: Long): Long =
        this?.takeIf { it > 0 }?.times(1000) ?: (default * 1000)

    private fun digest(numbers: List<Int>, idOf: (Int) -> Any?): String {
        val text = numbers.joinToString(",") { "$it:${idOf(it) ?: "-"}" }
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        /** One title id: `tt` + digits. Anything else is not an episode identity. */
        val TITLE_ID = Regex("^tt\\d+$")

        const val SEALED = "sealed"
        const val CATALOG_TTL_MILLIS = 24L * 60 * 60 * 1000
        const val MIN_TTL_MILLIS = 60L * 1000
        const val MAX_STORE_TTL_SECONDS = 7L * 24 * 60 * 60
    }
}
