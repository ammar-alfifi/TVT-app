package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.testing.fake.FakeContentFilterSettings
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * The watch log's order inside one dated batch.
 *
 * Marking a whole season writes one date to every episode at once, so the tie-break decides what
 * the log reads like: the numbers themselves, numerically — their text keys would slot 9 above
 * 10 and read a completed season backwards.
 */
class WatchLogOrderingTest {
    private val seasonNumberingDao = FakeSeasonNumberingDao()

    private val userMediaDao = StubUserMediaDao()
    private val episodeDao = StubEpisodeDao()
    private val repository = LibraryRepositoryImpl(
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        customListDao = StubCustomListDao(),
        smartListDao = StubSmartListDao(),
        listFolderDao = StubListFolderDao(),
        smartLists = StubSmartListRepository(),
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = FakeRatingsRepository(),
        seasonNumberingDao = seasonNumberingDao,
        contentFilter = FakeContentFilterSettings(),
        appScope = CoroutineScope(UnconfinedTestDispatcher()),
    )

    @Test
    fun `episodes sharing one watched date order numerically by season then episode`() = runTest {
        val numbers = (1..12).toList()
        episodeDao.upsertAll(
            numbers.map { number ->
                episodeRow(
                    episodeId = number.toLong(),
                    season = 1,
                    episode = number,
                    watched = true,
                    seasonTotal = numbers.size,
                )
            },
        )

        val log = repository.observeWatchLog().first()

        // One batch, one date: the highest episode leads, and the numbers descend as numbers.
        assertThat(log.map { it.episode })
            .containsExactlyElementsIn(numbers.sortedDescending())
            .inOrder()
    }
}
