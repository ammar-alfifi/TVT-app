package com.alfifi.tvtracker.core.testing.fake

import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * In-memory [RankRepository] shared by the browse/data tests: the union of the former
 * browse copy (refresh recording, failure and hang knobs) and the former mediator copy
 * (a seeded [ranking] answer and its request log). Defaults reproduce both: an empty
 * ranking answers empty everywhere.
 */
class FakeRankRepository(
    private val ranking: List<GlobalRankEntry> = emptyList(),
) : RankRepository {

    /** `(by, minImdbVotes)` of every `refresh` call. */
    val refreshes = mutableListOf<Pair<RankBy, Int>>()

    /** `(by, minImdbVotes)` of every `ranking` lookup. */
    val rankingRequests = mutableListOf<Pair<RankBy, Int>>()

    /** When set, `refresh` throws it after recording the call. */
    var failure: Throwable? = null

    /** When true, `refresh` suspends until cancelled, so an in-flight refresh can be staged. */
    var hang: Boolean = false

    /** How many hanging refreshes were cancelled mid-flight. */
    var cancelledRefreshes: Int = 0

    override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> {
        rankingRequests += by to minImdbVotes
        return ranking
    }

    override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? {
        refreshes += by to minImdbVotes
        failure?.let { throw it }
        if (hang) {
            try {
                CompletableDeferred<Unit>().await()
            } catch (error: CancellationException) {
                cancelledRefreshes += 1
                throw error
            }
        }
        return ranking
    }

    override suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> =
        ranking.take(limit)
}
