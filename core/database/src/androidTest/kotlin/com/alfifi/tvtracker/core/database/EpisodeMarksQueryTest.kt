package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which episodes «تقييماتي ← الحلقات» holds, pinned against a real SQLite database.
 *
 * The list is defined by one WHERE clause, and that clause decides whether a review the user wrote
 * exists in the app at all: the sheet saves the score, the heart and the review independently, so a
 * review written before any score must still be listed. The counter is asserted beside the list
 * because the library header and the profile stats read it — a list of four under a header of two
 * is the same bug wearing a hat.
 */
@RunWith(AndroidJUnit4::class)
class EpisodeMarksQueryTest {

    private lateinit var db: TvDatabase
    private lateinit var dao: EpisodeDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            TvDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.episodeDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun scoredEpisodeIsListed() = runBlocking {
        insert(episode = 1, rating = 8.5, ratedAt = 100L)

        assertEquals(listOf(1), listed().map { it.episode })
        assertEquals(1, counted())
    }

    @Test
    fun reviewWithoutScoreIsListed() = runBlocking {
        insert(episode = 2, review = "حلقة تقلب الموسم")

        assertEquals(listOf(2), listed().map { it.episode })
        assertEquals(1, counted())
    }

    @Test
    fun blankReviewIsNotAMark() = runBlocking {
        insert(episode = 3, review = "   ")

        assertEquals(emptyList<Int>(), listed().map { it.episode })
        assertEquals(0, counted())
    }

    @Test
    fun likedEpisodeIsListed() = runBlocking {
        insert(episode = 4, liked = true)

        assertEquals(listOf(4), listed().map { it.episode })
        assertEquals(1, counted())
    }

    @Test
    fun episodeWithoutMarksIsNotListedEvenWhenWatched() = runBlocking {
        insert(episode = 5, watched = true, seasonTotal = 10)

        assertEquals(emptyList<Int>(), listed().map { it.episode })
        assertEquals(0, counted())
    }

    @Test
    fun counterMatchesTheList() = runBlocking {
        insert(episode = 1, rating = 6.0, ratedAt = 300L)
        insert(episode = 2, review = "مراجعة بلا نجوم")
        insert(episode = 3, liked = true)
        insert(episode = 4, watched = true)

        assertEquals(listOf(1, 2, 3), listed().map { it.episode })
        assertEquals(listed().size, counted())
    }

    private suspend fun listed() = dao.observeRated().first()

    private suspend fun counted() = dao.observeRatedCount().first()

    private suspend fun insert(
        episode: Int,
        rating: Double? = null,
        review: String? = null,
        liked: Boolean = false,
        watched: Boolean = false,
        ratedAt: Long? = null,
        seasonTotal: Int? = null,
    ) {
        dao.upsertAll(
            listOf(
                EpisodeEntity(
                    episodeId = SHOW_ID * 1000 + episode,
                    showId = SHOW_ID,
                    mediaType = "tv",
                    season = 1,
                    episode = episode,
                    title = "الحلقة $episode",
                    isWatched = watched,
                    watchedAt = if (watched) ratedAt ?: 0L else null,
                    userRating = rating,
                    ratedAt = ratedAt,
                    isLiked = liked,
                    review = review,
                    seasonTotal = seasonTotal,
                ),
            ),
        )
    }

    private companion object {
        const val SHOW_ID = 1399L
    }
}
