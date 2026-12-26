package com.alfifi.tvtracker.feature.library

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * «الأحدث» orders a pinned list by the date that list is about — the date printed on each row —
 * never by when the row was last touched (`updatedAt`), which is what an edit or a backlog log
 * bumps. Each test puts the two dates in opposite orders so the old key would fail it.
 */
class PinnedSortComparatorTest {

    @Test
    fun `recent on watched follows the watch date, not the last touch`() {
        val watchedLongAgoLoggedLast = libraryEntry(
            mediaId = 1,
            isWatched = true,
            watchedAt = 100L,
            updatedAt = 900L,
        )
        val watchedRecentlyLoggedFirst = libraryEntry(
            mediaId = 2,
            isWatched = true,
            watchedAt = 800L,
            updatedAt = 200L,
        )

        val sorted = listOf(watchedLongAgoLoggedLast, watchedRecentlyLoggedFirst)
            .sortedWith(PinnedSort.RECENT.comparator(PinnedListKind.WATCHED))

        assertThat(sorted.map { it.mediaId }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `recent on watchlist follows the date joined, not the last touch`() {
        val joinedLongAgoTouchedLast = libraryEntry(
            mediaId = 1,
            isInWatchlist = true,
            createdAt = 100L,
            updatedAt = 900L,
        )
        val joinedRecently = libraryEntry(
            mediaId = 2,
            isInWatchlist = true,
            createdAt = 800L,
            updatedAt = 200L,
        )

        val sorted = listOf(joinedLongAgoTouchedLast, joinedRecently)
            .sortedWith(PinnedSort.RECENT.comparator(PinnedListKind.WATCHLIST))

        assertThat(sorted.map { it.mediaId }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `recent on rated follows the rating date, falling back to the last touch`() {
        val ratedLongAgoTouchedLast = libraryEntry(
            mediaId = 1,
            userRating = 8.0,
            ratedAt = 100L,
            updatedAt = 900L,
        )
        val ratedRecently = libraryEntry(
            mediaId = 2,
            userRating = 8.0,
            ratedAt = 800L,
            updatedAt = 200L,
        )
        val ratedBeforeTheColumn = libraryEntry(
            mediaId = 3,
            userRating = 8.0,
            ratedAt = null,
            updatedAt = 500L,
        )

        val sorted = listOf(ratedLongAgoTouchedLast, ratedRecently, ratedBeforeTheColumn)
            .sortedWith(PinnedSort.RECENT.comparator(PinnedListKind.RATED))

        assertThat(sorted.map { it.mediaId }).containsExactly(2L, 3L, 1L).inOrder()
    }

    @Test
    fun `a rating that was never dated prints no date`() {
        val undatedRating = libraryEntry(
            mediaId = 1,
            userRating = 8.0,
            ratedAt = null,
            updatedAt = 900L,
        )

        // The row must not present the last touch as its rating date.
        assertThat(undatedRating.listDate(PinnedListKind.RATED)).isNull()
        assertThat(undatedRating.toRow(0, PinnedListKind.RATED).ratedAt).isNull()
    }

    @Test
    fun `recent falls back to the last touch when the list date was never recorded`() {
        val undated = libraryEntry(mediaId = 1, isWatched = true, watchedAt = null, updatedAt = 300L)
        val dated = libraryEntry(mediaId = 2, isWatched = true, watchedAt = 100L, updatedAt = 900L)

        val sorted = listOf(dated, undated)
            .sortedWith(PinnedSort.RECENT.comparator(PinnedListKind.WATCHED))

        assertThat(sorted.map { it.mediaId }).containsExactly(1L, 2L).inOrder()
    }

    @Test
    fun `the row date and the recent order agree on every pinned list`() {
        val entries = listOf(
            libraryEntry(
                mediaId = 1,
                createdAt = 300L,
                watchedAt = 300L,
                ratedAt = 300L,
                updatedAt = 900L,
            ),
            libraryEntry(
                mediaId = 2,
                createdAt = 700L,
                watchedAt = 700L,
                ratedAt = 700L,
                updatedAt = 100L,
            ),
        )

        for (kind in PinnedListKind.entries) {
            val sorted = entries.sortedWith(PinnedSort.RECENT.comparator(kind))
            val rowDates = sorted.map { it.listDate(kind) ?: it.updatedAt }
            assertThat(rowDates).containsExactlyElementsIn(rowDates.sortedDescending()).inOrder()
            assertThat(rowDates[0] > rowDates[1]).isTrue()
        }
    }

    @Test
    fun `highest still orders by rating with the last touch as tie-break`() {
        val lowTouchedLast = libraryEntry(mediaId = 1, userRating = 3.0, updatedAt = 900L)
        val high = libraryEntry(mediaId = 2, userRating = 9.0, updatedAt = 100L)
        val lowTouchedFirst = libraryEntry(mediaId = 3, userRating = 3.0, updatedAt = 200L)

        val sorted = listOf(lowTouchedLast, high, lowTouchedFirst)
            .sortedWith(PinnedSort.HIGHEST.comparator(PinnedListKind.RATED))

        assertThat(sorted.map { it.mediaId }).containsExactly(2L, 1L, 3L).inOrder()
    }
}
