package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The scan follows by derivation, not by a stored toggle: a watched movie, a finished series,
 * and a series with a single watched episode are followed; a merely watchlisted title and a
 * stored follow row for an unwatched title are not. The stored follow has no say any more —
 * marking and unmarking the watch log is the only subscription edit there is.
 */
@RunWith(AndroidJUnit4::class)
class WatchedFollowsQueryTest {

    private lateinit var db: TvDatabase
    private lateinit var context: Context

    @Before
    fun open() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() = db.close()

    @Test
    fun watched_titles_and_series_with_a_watched_episode_are_followed() = runBlocking {
        // A finished series and a watched movie: the watched flag alone follows them.
        title(id = 1, type = "tv", watched = true)
        title(id = 2, type = "movie", watched = true, releaseDate = "2026-01-01")
        // A series in progress: no flag, one watched episode, and its naming row exists.
        title(id = 3, type = "tv", watched = false)
        episode(showId = 3, watched = true)
        // A series known only through a watched episode: no naming row at all yet.
        episode(showId = 4, watched = true)
        // Nothing watched: episodes exist but none is ticked, and a watchlist movie.
        title(id = 5, type = "tv", watched = false)
        episode(showId = 5, watched = false)
        title(id = 6, type = "movie", watched = false, watchlist = true, releaseDate = "2026-02-01")
        // A stored follow for an unwatched series: the web ledger, never the scan's list.
        db.notificationFollowDao().upsert(
            NotificationFollowEntity(
                mediaId = 5,
                mediaType = "tv",
                title = "Stored",
                posterPath = null,
                createdAt = 1L,
            ),
        )

        val follows = db.notificationFollowDao().watchedFollows()

        assertEquals(
            setOf(1L to "tv", 2L to "movie", 3L to "tv", 4L to "tv"),
            follows.mapTo(mutableSetOf()) { it.mediaId to it.mediaType },
        )
        // The episode-only series still joins once, nameless until the snapshot source answers.
        val orphan = follows.single { it.mediaId == 4L }
        assertEquals("", orphan.title)
        assertEquals("tv", follows.single { it.mediaId == 3L }.mediaType)

        // The movie source reads both decisions: watched joins watchlisted, dated rows only.
        val releases = db.userMediaDao().watchedOrWatchlistMovieReleases()
        assertEquals(setOf(2L, 6L), releases.mapTo(mutableSetOf()) { it.mediaId })
        assertTrue(db.notificationFollowDao().watchedFollows().none { it.mediaId == 5L })
    }

    private suspend fun title(
        id: Long,
        type: String,
        watched: Boolean,
        watchlist: Boolean = false,
        releaseDate: String? = null,
    ) {
        db.userMediaDao().upsert(
            UserMediaEntity(
                mediaId = id,
                mediaType = type,
                title = "Title $id",
                posterPath = null,
                backdropPath = null,
                userRating = null,
                review = null,
                isLiked = false,
                isInWatchlist = watchlist,
                isWatched = watched,
                watchedAt = if (watched) 100L else null,
                releaseDate = releaseDate,
                createdAt = 1L,
                updatedAt = 2L,
            ),
        )
    }

    private suspend fun episode(showId: Long, watched: Boolean) {
        db.episodeDao().upsertAll(
            listOf(
                EpisodeEntity(
                    episodeId = null,
                    showId = showId,
                    mediaType = "tv",
                    season = 1,
                    episode = 1,
                    title = null,
                    isWatched = watched,
                    watchedAt = if (watched) 100L else null,
                    userRating = null,
                ),
            ),
        )
    }
}
