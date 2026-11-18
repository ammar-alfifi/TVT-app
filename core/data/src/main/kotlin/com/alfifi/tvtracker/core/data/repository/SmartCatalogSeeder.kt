package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Puts the app's bundled IMDb universe into the work catalog once, without a network request.
 *
 * A smart list can only match works it knows about. Before this seed, the universe was whatever
 * the user happened to scroll in Explore, so a fresh install saw "لا شيء يطابق الشروط" even for a
 * rule the bundled top charts could answer. The seed uses its own feed label: Explore never pages
 * it, a normal feed refresh never clears it, and the single-unit timestamp makes every live cache
 * or personal row win de-duplication in `SmartListSql`.
 */
@Singleton
class SmartCatalogSeeder @Inject constructor(
    private val browseDao: BrowseDao,
    private val rankRepository: RankRepository,
    private val transactionRunner: TransactionRunner,
) {

    /** Idempotent for the process and across launches: one non-empty seed label is enough. */
    suspend fun seedOnce() {
        if (browseDao.count(LABEL) > 0) return
        val entries = MediaKind.entries.flatMap { kind ->
            rankRepository.works(RankBy.VOTES, kind, Int.MAX_VALUE) +
                rankRepository.works(RankBy.RATING, kind, Int.MAX_VALUE)
        }
        val rows = entries.asSequence()
            .filter { it.tmdbId != null && it.kind != null && !it.title.isNullOrBlank() }
            .distinctBy { it.kind to it.tmdbId }
            .mapIndexed { index, entry -> entry.toBrowseRow(index) }
            .toList()
        if (rows.isEmpty()) return
        transactionRunner.run { browseDao.insertAll(rows) }
    }

    private fun GlobalRankEntry.toBrowseRow(index: Int) = BrowseItemEntity(
        label = LABEL,
        orderIndex = index,
        mediaId = tmdbId!!,
        mediaType = kind!!,
        title = title!!,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        releaseDate = year?.let { "$it-01-01" },
        imdbRating = rating,
        imdbVotes = votes,
        ratingSource = if (rating != null) RATING_SOURCE else null,
        isAdult = false,
        fetchedAt = SEED_STAMP,
    )

    private companion object {
        const val LABEL = "smart|catalog-seed"
        const val SEED_STAMP = 1L
        const val RATING_SOURCE = "IMDB"
    }
}
