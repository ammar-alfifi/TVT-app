package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy

/**
 * The global IMDb ranking that orders the "الأكثر رواجاً" and "الأعلى تقييماً" browse feeds.
 *
 * Reads are instant and offline-first: the Room cache written by the last successful `/top` answer
 * is the first source (and stays it for every later run), the in-app seed bootstraps the very first
 * run — or covers a network failure — and a [refresh] replaces the cached ordering in one atomic
 * write so it is never modified gradually or after the items it orders have appeared.
 */
interface RankRepository {

    /**
     * The current ranking for [by] without touching the network: the cached `/top` answer first,
     * the bundled seed when nothing is cached yet, and an empty list when neither is available (the
     * caller then keeps the provider's order). Never throws.
     *
     * [minImdbVotes] selects the cache entry the matching `/top` nomination was stored under.
     */
    suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>

    /**
     * Asks the store for a fresh ranking (`min` = [minImdbVotes], nominated server-side) and
     * replaces the cached ordering in one atomic Room write. Returns the new ranking, or null when
     * the store could not answer — the caller keeps whatever [ranking] returned. Never throws.
     */
    suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>?

    /**
     * The app's IMDb universe for one kind, ordered by [by] and carrying the artwork the bundled
     * seed holds (title, poster, year).
     *
     * This is the source of the «أشهر الأعمال» and «الأعلى تقييماً» rows: the ordering is the IMDb
     * one by construction — the seed is generated from the IMDb vote counts, and the live `/top`
     * answer refreshes it — while the artwork comes from the seed, so the rows render offline.
     */
    suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry>
}
