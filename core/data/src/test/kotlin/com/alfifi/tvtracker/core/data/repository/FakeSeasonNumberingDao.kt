package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity

/**
 * In-memory [SeasonNumberingDao] for the JVM tests that build a resolver or a repository.
 *
 * It stores exactly what production stores: one seal per season and the spine's numbers. A test
 * seeds [seals] / [spines] to describe «already resolved», or reads them after a resolve.
 */
class FakeSeasonNumberingDao : SeasonNumberingDao {
    val seals = mutableMapOf<Triple<Long, String, Int>, SeasonNumberingEntity>()
    val spines = mutableMapOf<Triple<Long, String, Int>, List<EpisodeNumberEntity>>()

    /** Every DAO write (seal, numbers, delete) so an unchanged open can be proven write-free. */
    var writes = 0
        private set

    /** Every [seal] read, so a caller's per-season query count can be measured. */
    var sealCalls = 0
        private set

    /** Every [numbers] read, so a caller's per-season query count can be measured. */
    var numbersCalls = 0
        private set

    private fun key(showId: Long, mediaType: String, season: Int) = Triple(showId, mediaType, season)

    override suspend fun seal(showId: Long, mediaType: String, season: Int): SeasonNumberingEntity? {
        sealCalls++
        return seals[key(showId, mediaType, season)]
    }

    override suspend fun upsertSeal(entity: SeasonNumberingEntity) {
        writes++
        seals[key(entity.showId, entity.mediaType, entity.season)] = entity
    }

    override suspend fun deleteSeal(showId: Long, mediaType: String, season: Int) {
        seals.remove(key(showId, mediaType, season))
    }

    override suspend fun numbers(showId: Long, mediaType: String, season: Int): List<EpisodeNumberEntity> {
        numbersCalls++
        return spines[key(showId, mediaType, season)].orEmpty().sortedBy { it.episode }
    }

    override suspend fun deleteNumbers(showId: Long, mediaType: String, season: Int) {
        writes++
        spines.remove(key(showId, mediaType, season))
    }

    override suspend fun upsertNumbers(rows: List<EpisodeNumberEntity>) {
        writes++
        rows.groupBy { key(it.showId, it.mediaType, it.season) }.forEach { (key, group) ->
            spines[key] = (spines[key].orEmpty() + group).distinctBy { it.episode }.sortedBy { it.episode }
        }
    }
}
