package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.dao.SmartListPreviewRow
import com.alfifi.tvtracker.core.database.dao.SmartListQueryParams
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The smart list's query, pinned against a real SQLite database.
 *
 * The rules are all applied in SQL, so this is the only place their semantics can be proven: which
 * rows a list holds by default (the whole catalog, not just the library), that an unknown value
 * never satisfies a rule, that a work cached under several feeds appears once, and that the order
 * is total.
 */
@RunWith(AndroidJUnit4::class)
class SmartListQueryTest {

    private val LIST_ID = 41L

    private lateinit var db: TvDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            TvDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun defaultListHoldsWholeCatalogWithoutLibrary() = runBlocking {
        cached(title = "Heat", mediaId = 941, year = "1995", imdb = 8.3)

        val rows = matches()

        assertEquals(listOf("Heat"), rows.map { it.title })
        assertFalse(rows.single().isWatched)
    }

    @Test
    fun aWorkThatLivesOnlyInAHandBuiltListIsStillAllWorks() = runBlocking {
        db.customListDao().upsertItem(
            CustomListItemEntity(
                listId = 9L,
                itemKey = "movie:999",
                itemType = "movie",
                position = 0,
                title = "من قوائمي",
                imagePath = "poster.jpg",
                imageKind = "POSTER",
                addedAt = 1000,
            ),
        )

        assertEquals("من قوائمي", matches().single().title)
        assertEquals(1, preview()?.itemCount)
    }

    @Test
    fun workCachedInTwoFeedsIsListedOnce() = runBlocking {
        cached(title = "Heat", mediaId = 941, year = "1995", imdb = 8.3, label = "browse|popular")
        cached(title = "Heat", mediaId = 941, year = "1995", imdb = 8.3, label = "browse|rating")

        assertEquals(1, matches().size)
    }

    @Test
    fun unwatchedKeepsCatalogAndDropsWatched() =
        runBlocking {
            cached(title = "Heat", mediaId = 941, year = "1995", imdb = 8.3)
            cached(title = "Sicario", mediaId = 273481, year = "2015", imdb = 7.6)
            library(mediaId = 273481, title = "Sicario", year = "2015", imdb = 7.6, watched = true)

            val rows = matches(status = 1)

            assertEquals(listOf("Heat"), rows.map { it.title })
        }

    @Test
    fun watchedKeepsOnlyWatchedLibraryRow() = runBlocking {
        cached(title = "Heat", mediaId = 941, year = "1995", imdb = 8.3)
        library(mediaId = 941, title = "Heat", year = "1995", imdb = 8.3, watched = true)

        assertEquals(listOf("Heat"), matches(status = 2).map { it.title })
        assertTrue(matches(status = 1).isEmpty())
    }

    @Test
    fun yearWindowIsInclusiveAndUndatedFails() = runBlocking {
        cached(title = "Before", mediaId = 1, year = "1999", imdb = 7.0)
        cached(title = "First", mediaId = 2, year = "2000", imdb = 7.0)
        cached(title = "Last", mediaId = 3, year = "2016", imdb = 7.0)
        cached(title = "After", mediaId = 4, year = "2017", imdb = 7.0)
        cached(title = "Undated", mediaId = 5, year = null, imdb = 7.0)

        val rows = matches(yearFrom = 2000, yearTo = 2016)

        // Both carry the same score, so the year decides: the newer one first.
        assertEquals(listOf("Last", "First"), rows.map { it.title })
    }

    @Test
    fun imdbFloorDropsUnknownAndAcceptsExact() = runBlocking {
        cached(title = "Exact", mediaId = 1, year = "2010", imdb = 8.0)
        cached(title = "Low", mediaId = 2, year = "2010", imdb = 7.9)
        cached(title = "Unknown", mediaId = 3, year = "2010", imdb = null)

        assertEquals(listOf("Exact"), matches(minImdb = 8.0).map { it.title })
    }

    @Test
    fun libraryScoreFillsAFreshUnratedCacheRow() = runBlocking {
        cached(title = "Work", mediaId = 100, year = "2020", imdb = null)
        // The library snapshot is older, so the unrated cache row wins the whole-row de-dup.
        library(mediaId = 100, title = "Work", year = "2020", imdb = 8.7)

        val rows = matches(minImdb = 8.0)

        assertEquals(listOf("Work"), rows.map { it.title })
        assertEquals(8.7, rows.single().imdbRating)
    }

    @Test
    fun aYearKnownOnlyToTheLibraryStillSatisfiesTheYearRule() = runBlocking {
        cached(title = "Work", mediaId = 101, year = null, imdb = 8.0)
        library(mediaId = 101, title = "Work", year = "2010", imdb = 8.0)

        assertEquals(listOf("Work"), matches(yearFrom = 2000, yearTo = 2015).map { it.title })
    }

    @Test
    fun aRatingOnAManualListRowSatisfiesMyRatingRule() = runBlocking {
        db.customListDao().upsertItem(
            CustomListItemEntity(
                listId = 9L,
                itemKey = "movie:777",
                itemType = "movie",
                position = 0,
                title = "من قوائمي",
                imagePath = "poster.jpg",
                imageKind = "POSTER",
                personalRating = 9.0,
                addedAt = 1000,
            ),
        )

        assertEquals(listOf("من قوائمي"), matches(minUserRating = 8.5).map { it.title })
    }

    @Test
    fun myRatingFloorReadsLibraryRowOnly() = runBlocking {
        library(mediaId = 941, title = "Heat", year = "1995", imdb = 8.3, myRating = 9.0)
        library(mediaId = 500, title = "Unrated", year = "1994", imdb = 8.0)

        assertEquals(listOf("Heat"), matches(minUserRating = 8.5).map { it.title })
    }

    @Test
    fun orderIsScoreThenYearThenId() = runBlocking {
        cached(title = "Older", mediaId = 3, year = "1995", imdb = 8.0)
        cached(title = "Newer", mediaId = 2, year = "2015", imdb = 8.0)
        cached(title = "Unscored", mediaId = 1, year = "2020", imdb = null)

        assertEquals(listOf("Newer", "Older", "Unscored"), matches().map { it.title })
    }

    @Test
    fun adultRowHiddenUnlessFilterOff() = runBlocking {
        library(mediaId = 941, title = "Adult", year = "1995", imdb = 8.3, adult = true)

        assertTrue(matches(hideAdult = true).isEmpty())
        assertEquals(listOf("Adult"), matches(hideAdult = false).map { it.title })
    }

    @Test
    fun excludedWorkLeavesBothRowsAndCount() = runBlocking {
        cached(title = "Top", mediaId = 1, year = "2010", imdb = 9.0, poster = "/top.jpg")
        cached(title = "Next", mediaId = 2, year = "2010", imdb = 8.5, poster = "/next.jpg")
        excluded(listId = LIST_ID, mediaType = "movie", mediaId = 1)

        assertEquals(listOf("Next"), matches(excludedListId = LIST_ID).map { it.title })
        // The hub tile tells the same story: hiding a work changes the count and the cover.
        assertEquals(1, preview(excludedListId = LIST_ID)?.itemCount)
        assertEquals("/next.jpg", preview(excludedListId = LIST_ID)?.coverPath)

        // Another list is untouched by this one's exclusion.
        assertEquals(2, matches().size)
    }

    @Test
    fun previewCountsMatchesAndKeepsTheTopPoster() = runBlocking {
        cached(title = "Top", mediaId = 1, year = "2010", imdb = 9.0, poster = "/top.jpg")
        cached(title = "Next", mediaId = 2, year = "2010", imdb = 8.5, poster = "/next.jpg")
        cached(title = "Low", mediaId = 3, year = "2010", imdb = 7.0, poster = "/low.jpg")
        library(mediaId = 900, title = "Mine", year = "1995", imdb = 6.0, myRating = 9.0)

        val wide = preview()
        assertEquals(4, wide?.itemCount)
        assertEquals("/top.jpg", wide?.coverPath)

        val narrowed = preview(minImdb = 8.0)
        assertEquals(2, narrowed?.itemCount)
        assertEquals("/top.jpg", narrowed?.coverPath)

        val empty = preview(minImdb = 9.5)
        assertEquals(0, empty?.itemCount)
        assertEquals(null, empty?.coverPath)
    }

    private fun matches(
        mediaType: String? = null,
        hideAdult: Boolean = true,
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minImdb: Double? = null,
        minUserRating: Double? = null,
        status: Int = 0,
        excludedListId: Long? = null,
    ): List<SmartListItemRow> = runBlocking {
        db.smartListDao()
            .observeMatches(
                SmartListQueryParams(
                    mediaType = mediaType,
                    hideAdult = hideAdult,
                    yearFrom = yearFrom,
                    yearTo = yearTo,
                    minImdb = minImdb,
                    minUserRating = minUserRating,
                    status = status,
                    excludedListId = excludedListId,
                ),
            )
            .first()
    }

    private fun preview(
        mediaType: String? = null,
        hideAdult: Boolean = true,
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minImdb: Double? = null,
        minUserRating: Double? = null,
        status: Int = 0,
        excludedListId: Long? = null,
    ): SmartListPreviewRow? = runBlocking {
        db.smartListDao().preview(
            SmartListQueryParams(
                mediaType = mediaType,
                hideAdult = hideAdult,
                yearFrom = yearFrom,
                yearTo = yearTo,
                minImdb = minImdb,
                minUserRating = minUserRating,
                status = status,
                excludedListId = excludedListId,
            ),
        )
    }

    private suspend fun excluded(listId: Long, mediaType: String, mediaId: Long) {
        db.customListExclusionDao().insert(
            CustomListExclusionEntity(
                listId = listId,
                mediaType = mediaType,
                mediaId = mediaId,
                createdAt = 0,
            ),
        )
    }

    private suspend fun cached(
        title: String,
        mediaId: Long,
        year: String?,
        imdb: Double?,
        poster: String? = null,
        label: String = "browse|popular",
        mediaType: String = "movie",
    ) {
        db.browseDao().insertAll(
            listOf(
                BrowseItemEntity(
                    label = label,
                    orderIndex = 0,
                    mediaId = mediaId,
                    mediaType = mediaType,
                    title = title,
                    posterPath = poster,
                    backdropPath = null,
                    overview = null,
                    releaseDate = year?.let { "$it-01-01" },
                    imdbRating = imdb,
                    fetchedAt = mediaId,
                ),
            ),
        )
    }

    private suspend fun library(
        mediaId: Long,
        title: String,
        year: String?,
        imdb: Double?,
        watched: Boolean = false,
        myRating: Double? = null,
        adult: Boolean = false,
        mediaType: String = "movie",
    ) {
        db.userMediaDao().upsert(
            UserMediaEntity(
                mediaId = mediaId,
                mediaType = mediaType,
                title = title,
                posterPath = null,
                backdropPath = null,
                userRating = myRating,
                review = null,
                isLiked = false,
                isInWatchlist = false,
                isWatched = watched,
                watchedAt = null,
                releaseDate = year?.let { "$it-01-01" },
                imdbRating = imdb,
                isAdult = adult,
                createdAt = 0,
                updatedAt = 0,
            ),
        )
    }
}
