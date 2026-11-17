package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.model.DbTopItem
import com.alfifi.tvtracker.core.network.model.DbTopResponse
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Global ranking store (`/api/db/v1/top` → Room cache → bundled seed).
 *
 * Read path ([ranking]) is instant and offline-first: the cached `/top` answer is the first source
 * from the second run on, and the seed bootstraps the first run — or covers a total network
 * failure — so the feed is ordered by the real global ranking from its very first render.
 *
 * Write path ([refresh]) is atomic: the whole ordering is computed first and then stored in one
 * Room upsert, so the cached order is never modified gradually and never re-sorts items the user
 * has already seen (new orderings only shape later inserts).
 */
@Singleton
class RankRepositoryImpl @Inject constructor(
    private val dbApi: DbApi,
    private val apiCache: ApiCacheStore,
    private val seedSource: RankSeedSource,
    private val json: Json,
) : RankRepository {

    /** Parsed `imdb-top-seed.json` per kind, once per process. */
    private var topCharts: Map<String, List<GlobalRankEntry>>? = null

    /** The bundled vote seed never changes at runtime: parse it once instead of on every APPEND. */
    private val parsedSeed: List<GlobalRankEntry>? by lazy {
        seedSource.read()
            ?.let { raw -> RankSeedParser.parse(raw, json) }
            ?.takeIf { it.isNotEmpty() }
    }

    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> =
        cached(by, minImdbVotes) ?: parsedSeed ?: emptyList()

    /**
     * The app's IMDb universe for one kind, ordered by [by].
     *
     * The bundled seed carries the artwork (title, poster, year) *and* the IMDb score of every
     * title the app knows, so the rows render without a single network call. The votes ranking is
     * the seed's own rank order, refined by the live `/top` answer when the cache holds one; the
     * rating ranking is IMDb's published Top 250 chart (`imdb-top-seed.json`) taken as-is, with the
     * seed's average-rating sort only as the fallback when that asset is missing.
     */
    override suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> {
        // «الأعلى تقييماً» is IMDb's own chart, in IMDb's published order. Sorting the vote seed by
        // its average rating does not reproduce that list: a title with a 9.1 average and four
        // thousand votes outranks the canonical Top 250, and everything outside the seed is missing.
        val chart = if (by == RankBy.RATING) topChart(kind) else null
        return chart?.take(limit) ?: seedWorks(by, kind, limit)
    }

    /** The seed's own ordering, used for votes and as the fallback when the chart is missing. */
    private suspend fun seedWorks(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> {
        val universe = parsedSeed
            ?.filter { it.kind == kind.raw && it.tmdbId != null && it.title != null }
            .orEmpty()
        if (universe.isEmpty()) return emptyList()

        val ordered = when (by) {
            RankBy.VOTES -> universe.sortedBy { it.rank }
            RankBy.RATING -> universe.sortedWith(
                compareByDescending<GlobalRankEntry> { it.rating ?: 0.0 }
                    .thenByDescending { it.votes ?: 0 },
            )
        }
        val live = cached(RankBy.VOTES, MIN_IMDB_VOTES)
            ?.associate { it.imdbId to it.rank }
            .orEmpty()
        val refined = if (by == RankBy.VOTES && live.isNotEmpty()) {
            ordered.sortedBy { live[it.imdbId] ?: UNRANKED }
        } else {
            ordered
        }
        return refined.take(limit)
    }

    override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? {
        val response = runCatching {
            dbApi.top(by = by.apiValue, limit = TOP_LIMIT, min = minImdbVotes)
        }.getOrNull() ?: return null
        val entries = response.toEntries()
        // One upsert replaces the previous ordering in a single Room write ("دفعة واحدة").
        apiCache.put(
            key = cacheKey(by, minImdbVotes),
            payload = json.encodeToString(DbTopResponse.serializer(), response),
            ttlMillis = RANK_TTL_MILLIS,
        )
        return entries
    }

    private suspend fun cached(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? {
        val entity = apiCache.getFresh(cacheKey(by, minImdbVotes)) ?: return null
        val decoded = runCatching {
            json.decodeFromString(DbTopResponse.serializer(), entity.payload)
        }.getOrNull()
        return decoded?.toEntries()?.takeIf { it.isNotEmpty() }
    }

    /** The IMDb chart of one kind, parsed once per process (the asset never changes at runtime). */
    private fun topChart(kind: MediaKind): List<GlobalRankEntry>? {
        val charts = topCharts ?: run {
            val parsed = seedSource.readTop()
                ?.let { raw -> RankTopParser.parse(raw, json) }
                .orEmpty()
            topCharts = parsed
            parsed
        }
        return charts[kind.raw]?.takeIf { it.isNotEmpty() }
    }

    private fun cacheKey(by: RankBy, minImdbVotes: Int): String =
        ApiCacheStore.keyFor("rank:top", by.apiValue, "min=$minImdbVotes")

    private companion object {
        /** The IMDb-vote floor the live ranking is cached under. */
        const val MIN_IMDB_VOTES = 50

        /** Titles the live ranking does not know sort behind every ranked title. */
        const val UNRANKED = Int.MAX_VALUE

        /** The `/top` contract serves at most two hundred ranked rows. */
        const val TOP_LIMIT = 200

        /** The global ranking drifts slowly; re-ask at most once a week. */
        const val RANK_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}

/** Ranked rows of a `/top` answer, dropped of unusable entries and restored to rank order. */
private fun DbTopResponse.toEntries(): List<GlobalRankEntry> = items
    .mapNotNull { it.toEntry() }
    .sortedBy { it.rank }

private fun DbTopItem.toEntry(): GlobalRankEntry? {
    val rankValue = rank
    return if (id.isBlank() || rankValue == null) {
        null
    } else {
        GlobalRankEntry(imdbId = id, rank = rankValue, rating = rating, votes = votes)
    }
}
