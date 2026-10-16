package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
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

    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> =
        cached(by, minImdbVotes) ?: seedRanking() ?: emptyList()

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

    private fun seedRanking(): List<GlobalRankEntry>? =
        seedSource.read()
            ?.let { raw -> RankSeedParser.parse(raw, json) }
            ?.takeIf { it.isNotEmpty() }

    private fun cacheKey(by: RankBy, minImdbVotes: Int): String =
        ApiCacheStore.keyFor("rank:top", by.apiValue, "min=$minImdbVotes")

    private companion object {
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
