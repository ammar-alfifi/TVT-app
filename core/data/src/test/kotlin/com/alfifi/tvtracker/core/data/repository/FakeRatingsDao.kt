package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity

/** One recorded write of a browse row's rating, with whatever source answered. */
data class BrowseUpdate(val rating: Double?, val votes: Int?, val source: String?)

/**
 * In-memory [RatingsDao] shared by the JVM tests that need a ratings cache (the ratings
 * repository and the season-numbering resolver). It records every write so a test can prove
 * «nothing changed, nothing written».
 */
class FakeRatingsDao : RatingsDao {

    val browseUpdates = mutableListOf<BrowseUpdate>()
    private val browseRows = mutableListOf<BrowseItemEntity>()
    private val ratings = mutableMapOf<String, ImdbRatingEntity>()
    private val externalIds = mutableMapOf<String, ExternalIdEntity>()
    private val episodeCache = mutableMapOf<Triple<String, Int, Int>, EpisodeRatingEntity>()

    /** Transaction-safety probe: true while a [TransactionRunner] block is running. */
    var inTransaction: () -> Boolean = { false }

    /** (DAO method, inTransaction) recorded at every write, for the transaction-safety tests. */
    val writeStates = mutableListOf<Pair<String, Boolean>>()

    /** Pre-populates the cache, as an earlier app version or the folder would have. */
    fun seed(entity: ImdbRatingEntity) {
        ratings[entity.imdbId] = entity
    }

    /** Pre-populates the local TMDB→IMDb bridge, as a resolved browse page would have. */
    fun seedExternalId(entity: ExternalIdEntity) {
        externalIds["${entity.mediaType}-${entity.mediaId}"] = entity
    }

    override suspend fun ratingOf(imdbId: String): ImdbRatingEntity? = ratings[imdbId]

    /** Every `ratingsOf` call size, so chunking above SQLite's variable ceiling is provable. */
    val ratingsOfCallSizes = mutableListOf<Int>()

    override suspend fun ratingsOf(imdbIds: List<String>): List<ImdbRatingEntity> {
        ratingsOfCallSizes += imdbIds.size
        return imdbIds.mapNotNull { ratings[it] }
    }

    override suspend fun putRatings(entities: List<ImdbRatingEntity>) {
        entities.forEach { ratings[it.imdbId] = it }
    }

    override suspend fun externalIdOf(mediaId: Long, mediaType: String): ExternalIdEntity? =
        externalIds["$mediaType-$mediaId"]

    /** عد4: the count of bridge reads, so the person page's N+1 stays out. */
    var externalIdReads = 0

    override suspend fun externalIdsOf(mediaIds: List<Long>): List<ExternalIdEntity> {
        externalIdReads++
        return externalIds.values.filter { it.mediaId in mediaIds }
    }

    override suspend fun putExternalId(entity: ExternalIdEntity) {
        writeStates += "putExternalId" to inTransaction()
        externalIds["${entity.mediaType}-${entity.mediaId}"] = entity
    }

    override suspend fun episodeRatings(showImdbId: String, season: Int): List<EpisodeRatingEntity> =
        episodeCache.values.filter { it.showImdbId == showImdbId && it.season == season }

    /** Every write of a season's rows, so a «nothing changed» open can be proven write-free. */
    var putEpisodeCalls = 0

    override suspend fun putEpisodeRatings(entities: List<EpisodeRatingEntity>) {
        putEpisodeCalls++
        entities.forEach { episodeCache[Triple(it.showImdbId, it.season, it.episode)] = it }
    }

    /** Every drop of a season's rows after a renumbering, with the transaction it ran in. */
    val deleteEpisodeCalls = mutableListOf<Pair<Pair<String, Int>, Boolean>>()

    override suspend fun deleteEpisodeRatings(showImdbId: String, season: Int) {
        val key = showImdbId to season
        deleteEpisodeCalls += key to inTransaction()
        episodeCache.keys.removeAll { it.first == showImdbId && it.second == season }
    }

    override suspend fun updateBrowseRating(
        label: String,
        mediaId: Long,
        mediaType: String,
        rating: Double?,
        votes: Int?,
        source: String?,
    ) {
        browseUpdates += BrowseUpdate(rating, votes, source)
        browseRows.replaceAll { row ->
            if (row.label == label && row.mediaId == mediaId && row.mediaType == mediaType) {
                row.copy(imdbRating = rating, imdbVotes = votes, ratingSource = source)
            } else {
                row
            }
        }
    }

    override suspend fun browseItems(label: String): List<BrowseItemEntity> =
        browseRows.filter { it.label == label }.sortedBy { it.orderIndex }

    override suspend fun updateBrowseOrder(
        label: String,
        mediaId: Long,
        mediaType: String,
        orderIndex: Int,
    ) {
        browseRows.replaceAll { row ->
            if (row.label == label && row.mediaId == mediaId && row.mediaType == mediaType) {
                row.copy(orderIndex = orderIndex)
            } else {
                row
            }
        }
    }

    override suspend fun updateUserMediaRating(
        mediaId: Long,
        mediaType: String,
        rating: Double?,
        source: String?,
    ) {
        writeStates += "updateUserMediaRating" to inTransaction()
    }
}
