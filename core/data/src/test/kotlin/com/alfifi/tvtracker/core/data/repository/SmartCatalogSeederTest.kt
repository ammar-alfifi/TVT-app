package com.alfifi.tvtracker.core.data.repository

import androidx.paging.PagingSource
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The seed fills the smart-list catalog offline, once, without touching a live feed's rows. */
class SmartCatalogSeederTest {

    private val browseDao = SeedBrowseDao()
    private val ranks = SeedRankRepository()
    private val seeder = SmartCatalogSeeder(
        browseDao = browseDao,
        rankRepository = ranks,
        transactionRunner = TransactionRunner { it() },
    )

    @Test
    fun `seed writes one dated row per work from both charts and both kinds`() = runTest {
        seeder.seedOnce()

        val rows = browseDao.items
        assertThat(rows.map { it.mediaId }).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(rows.map { it.mediaType }).containsExactly("movie", "movie", "tv").inOrder()
        assertThat(rows.map { it.imdbRating }).containsExactly(8.7, 9.1, 7.9).inOrder()
        assertThat(rows.map { it.releaseDate })
            .containsExactly("2010-01-01", "1999-01-01", "2020-01-01").inOrder()
        assertThat(rows.all { it.label == "smart|catalog-seed" && it.fetchedAt == 1L }).isTrue()
    }

    @Test
    fun `a second launch does not rewrite the seeded rows`() = runTest {
        seeder.seedOnce()
        ranks.calls = 0

        seeder.seedOnce()

        assertThat(browseDao.items).hasSize(3)
        assertThat(ranks.calls).isEqualTo(0)
    }

    @Test
    fun `rows without a work identity are skipped`() = runTest {
        ranks.entries = ranks.entries + GlobalRankEntry(imdbId = "tt0", rank = 99)

        seeder.seedOnce()

        assertThat(browseDao.items).hasSize(3)
    }

    private class SeedBrowseDao : BrowseDao {
        val items = mutableListOf<BrowseItemEntity>()
        override fun pagingSource(label: String): PagingSource<Int, BrowseItemEntity> =
            throw UnsupportedOperationException()
        override fun observeCount(label: String): Flow<Int> = flowOf(countBlocking(label))
        override suspend fun count(label: String): Int = countBlocking(label)
        override suspend fun insertAll(items: List<BrowseItemEntity>) {
            this.items.addAll(items)
        }
        override suspend fun clear(label: String) = Unit
        override suspend fun deleteFrom(label: String, fromIndex: Int) = Unit
        private fun countBlocking(label: String) = items.count { it.label == label }
    }

    private class SeedRankRepository : RankRepository {
        var calls = 0
        var entries = listOf(
            GlobalRankEntry("tt1", 1, 8.7, 100_000, 1, "movie", "First", "/1.jpg", 2010),
            GlobalRankEntry("tt2", 2, 9.1, 90_000, 2, "movie", "Second", "/2.jpg", 1999),
            GlobalRankEntry("tt3", 3, 7.9, 80_000, 3, "tv", "Third", "/3.jpg", 2020),
        )

        override suspend fun ranking(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry> =
            entries
        override suspend fun refresh(by: RankBy, minImdbVotes: Int): List<GlobalRankEntry>? = null
        override suspend fun works(by: RankBy, kind: MediaKind, limit: Int): List<GlobalRankEntry> {
            calls++
            return entries.filter { it.kind == kind.raw }
        }
    }
}
