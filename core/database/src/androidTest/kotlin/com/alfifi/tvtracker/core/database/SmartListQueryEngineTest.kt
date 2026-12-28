package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.dao.SmartListPreviewRow
import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The canonical plan on a real Android SQLite: one projection for rows, count and cover. */
@RunWith(AndroidJUnit4::class)
class SmartListQueryEngineTest {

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
    fun a_work_in_two_feeds_is_one_row_and_a_partial_newer_snapshot_keeps_known_values() =
        runBlocking {
            browse(label = "a", id = 1, date = "2000-01-01", rating = 8.5, stamp = 10)
            browse(label = "b", id = 1, date = null, rating = null, stamp = 20)
            personal(id = 1, type = "movie", watched = false)

            val params = SmartListQuery.Params(
                scope = SmartListScope.MOVIES,
                minImdb = 8.0,
            )
            assertEquals(listOf(1L), rows(params).map { it.mediaId })
            assertEquals(1, preview(params)?.itemCount)
            assertEquals("Work 1", rows(params).single().title)
        }

    @Test
    fun watched_episode_progress_decides_a_series_and_its_own_row_stays_an_episode() =
        runBlocking {
            personal(id = 2, type = "tv", watched = false)
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                    "`title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`) " +
                    "VALUES (7, 2, 'tv', 1, 4, 'الحلقة', 1, 100, 9.0, 1)",
            )

            assertEquals(
                listOf(2L),
                rows(
                    SmartListQuery.Params(
                        scope = SmartListScope.WORKS,
                        watchState = SmartListWatchState.WATCHED,
                    ),
                ).map { it.mediaId },
            )

            val episodes = rows(SmartListQuery.Params(scope = SmartListScope.EPISODES))
            assertEquals("episode", episodes.single().mediaType)
            assertEquals(1, episodes.single().season)
            assertEquals(4, episodes.single().episode)
            assertEquals(9.0, episodes.single().userRating ?: 0.0, 0.0)
            assertNull(episodes.single().imdbRating)
        }

    @Test
    fun an_exclusion_leaves_the_other_episodes_of_the_show_alone() = runBlocking {
        list(id = 9)
        personal(id = 2, type = "tv", watched = false)
        episode(show = 2, season = 1, number = 1, watched = false)
        episode(show = 2, season = 1, number = 2, watched = false)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                "VALUES (9, 'tv:2:s1:e1', 1)",
        )

        val params = SmartListQuery.Params(
            scope = SmartListScope.EPISODES,
            excludedListId = 9,
        )
        assertEquals(listOf(2), rows(params).map { it.episode })
        assertEquals(1, preview(params)?.itemCount)
        assertEquals(2, rows(params.copy(excludedListId = null)).size)
    }

    @Test
    fun a_hidden_work_leaves_rows__count_and_cover_together() = runBlocking {
        list(id = 9)
        browse(label = "a", id = 1, date = "2000-01-01", rating = 8.0, stamp = 1)
        browse(label = "b", id = 2, date = "2001-01-01", rating = 7.0, stamp = 1)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                "VALUES (9, 'movie:1', 1)",
        )

        val params = SmartListQuery.Params(scope = SmartListScope.WORKS, excludedListId = 9)
        assertEquals(listOf(2L), rows(params).map { it.mediaId })
        assertEquals(1, preview(params)?.itemCount)
        assertEquals("/2.jpg", preview(params)?.coverPath)
    }

    @Test
    fun adult_filter_hides_confirmed_adult_works_and_keeps_unknown_ones() = runBlocking {
        browse(label = "a", id = 1, date = "2000-01-01", rating = null, stamp = 1, adult = true)
        browse(label = "b", id = 2, date = "2000-01-01", rating = null, stamp = 1)
        assertEquals(
            listOf(2L),
            rows(SmartListQuery.Params(scope = SmartListScope.WORKS)).map { it.mediaId },
        )
        assertEquals(
            listOf(1L, 2L),
            rows(
                SmartListQuery.Params(scope = SmartListScope.WORKS, hideAdult = false),
            ).map { it.mediaId },
        )
    }

    @Test
    fun an_untitled_episode_reports_no_title_instead_of_an_arabic_placeholder() = runBlocking {
        personal(id = 2, type = "tv", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`) " +
                "VALUES (71, 2, 'tv', 1, 4, '', 0, NULL, NULL, 0)",
        )

        // The screen owns the word for it, in its own language; the query must not invent one.
        assertNull(rows(SmartListQuery.Params(scope = SmartListScope.EPISODES)).single().title)
    }

    @Test
    fun pages_of_equal_scores_keep_a_stable_identity_order() = runBlocking {
        (1..5).forEach { id -> browse(label = "$id", id = id.toLong(), date = null, rating = 8.0, stamp = 1) }
        val seen = mutableListOf<Long>()
        listOf(0, 2, 4).forEach { offset ->
            seen += rows(
                SmartListQuery.Params(
                    scope = SmartListScope.WORKS,
                    sort = SmartListSort.RELEVANCE,
                    offset = offset,
                    limit = 2,
                ),
            ).map { it.mediaId }
        }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), seen)
    }

    @Test
    fun a_materialised_smart_row_is_kept_only_while_it_matches_the_rules() = runBlocking {
        list(id = 9)
        personal(id = 2, type = "tv", watched = false)
        // A work written by a personal edit inside the smart list: the query is what admits it.
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, `title`, " +
                "`imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                "VALUES (9, 'movie:7', 'movie', 0, 'Typed', 'POSTER', 9.0, 1, 0, 0)",
        )

        val movies = SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 9)
        assertEquals(listOf(7L), rows(movies).map { it.mediaId })

        // Narrowing the rules drops the row from the list without deleting it.
        val narrowed = movies.copy(yearFrom = 2000)
        assertEquals(emptyList<Long>(), rows(narrowed).map { it.mediaId })
    }

    @Test
    fun a_score_typed_on_this_list_row_wins_over_the_library_record() = runBlocking {
        list(id = 9)
        personal(id = 1, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL("UPDATE `user_media` SET `userRating` = 4.0 WHERE `mediaId` = 1")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, `title`, " +
                "`imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                "VALUES (9, 'movie:1', 'movie', 0, 'Work 1', 'POSTER', 9.0, 1, 1, 0)",
        )

        val row = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 9)).single()
        assertEquals(9.0, row.userRating ?: 0.0, 0.0)
        assertTrue(row.isLiked)

        // The count and the cover read the same value: «أدنى تقييمي» matches the card.
        val strict = SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 9, minMyRating = 8.0)
        assertEquals(1, rows(strict).size)
        // Without this list's row the library's own 4.0 is the only answer.
        assertEquals(0, rows(strict.copy(excludedListId = null)).size)
    }

    @Test
    fun the_rows_own_note_images_and_dates_win_over_the_library_record() = runBlocking {
        list(id = 9)
        personal(id = 1, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `review` = 'ملاحظة المكتبة', `watchedAt` = 100, " +
                "`createdAt` = 50 WHERE `mediaId` = 1",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`, " +
                "`review`, `customImagePath`, `secondaryImagePath`, `watchedDate`) VALUES " +
                "(9, 'movie:1', 'movie', 0, 'Work 1', 'POSTER', 9.0, 500, 1, 1, " +
                "'نص قائمتي', '/mine.jpg', '/second.jpg', 300)",
        )

        val row = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 9)).single()

        // (ع1): the row of this very list is what the card draws, in every field it carries.
        assertEquals("نص قائمتي", row.review)
        assertEquals("/mine.jpg", row.customImagePath)
        assertEquals("/second.jpg", row.secondaryImagePath)
        assertEquals(300L, row.watchedDate)
        assertEquals(500L, row.addedAt)
        assertTrue(row.reviewed)
        // Without this list the library's own note and date are the answer.
        val library = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES)).single()
        assertEquals("ملاحظة المكتبة", library.review)
        assertEquals(100L, library.watchedDate)
        assertNull(library.customImagePath)
    }

    @Test
    fun two_smart_lists_never_share_a_score_a_like_or_a_note() = runBlocking {
        list(id = 9)
        list(id = 10)
        personal(id = 1, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `userRating` = 4.0, `isLiked` = 0, `review` = 'مكتبية' " +
                "WHERE `mediaId` = 1",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`, " +
                "`review`, `customImagePath`) VALUES " +
                "(9, 'movie:1', 'movie', 0, 'Work 1', 'POSTER', 9.0, 1, 1, 1, 'A', '/a.jpg')",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`, " +
                "`review`, `customImagePath`) VALUES " +
                "(10, 'movie:1', 'movie', 0, 'Work 1', 'POSTER', 3.0, 1, 0, 0, 'B', '/b.jpg')",
        )

        val a = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 9)).single()
        val b = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 10)).single()
        // A list that never held this work reads the library's own row, not another list's.
        list(id = 11)
        val neither = rows(SmartListQuery.Params(scope = SmartListScope.MOVIES, excludedListId = 11)).single()

        // D-J: a score, a like and a note written in one list belong to that list alone.
        assertEquals(9.0, a.userRating ?: 0.0, 0.0)
        assertEquals(3.0, b.userRating ?: 0.0, 0.0)
        assertEquals(4.0, neither.userRating ?: 0.0, 0.0)
        assertTrue(a.isLiked)
        assertEquals(false, b.isLiked)
        assertEquals(false, neither.isLiked)
        assertEquals("A", a.review)
        assertEquals("B", b.review)
        assertEquals("مكتبية", neither.review)
        assertEquals("/a.jpg", a.customImagePath)
        assertEquals("/b.jpg", b.customImagePath)
        assertNull(neither.customImagePath)
    }

    @Test
    fun a_note_on_this_lists_episode_row_counts_for_its_review_rule() = runBlocking {
        list(id = 9)
        personal(id = 2, type = "tv", watched = false)
        episode(show = 2, season = 1, number = 1, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`, " +
                "`review`) VALUES (9, 'tv:2:s1:e1', 'episode', 0, 'E1', 'STILL', NULL, 1, 0, 1, " +
                "'مراجعة الحلقة')",
        )

        val episodes = SmartListQuery.Params(
            scope = SmartListScope.EPISODES,
            excludedListId = 9,
            reviewed = true,
        )

        // (19): the rule and the card read the same expression, so the note written here counts.
        assertEquals(listOf(2L), rows(episodes).map { it.mediaId })
        assertEquals("مراجعة الحلقة", rows(episodes).single().review)
        // Without this list the episode's own row has no note, so the rule matches nothing.
        assertEquals(0, rows(episodes.copy(excludedListId = null)).size)
    }

    @Test
    fun a_genre_rule_matches_known_genres_only() = runBlocking {
        // One film with genres from the catalogue, one from the library, one with none known.
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, `title`, " +
                "`releaseDate`, `imdbRating`, `isAdult`, `genreIds`, `fetchedAt`) " +
                "VALUES ('a', 0, 1, 'movie', 'Action', '2019-01-01', 7.0, 0, '28,35', 1)",
        )
        personal(id = 2, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `genres` = '35' WHERE `mediaId` = 2",
        )
        personal(id = 3, type = "movie", watched = false)

        val action = SmartListQuery.Params(scope = SmartListScope.MOVIES, genreIds = listOf(28))
        // The catalogue row matches; the library row is a comedy; the third has no genres at all.
        assertEquals(listOf(1L), rows(action).map { it.mediaId })
        assertEquals(
            listOf(1L, 2L),
            rows(action.copy(genreIds = listOf(35))).map { it.mediaId },
        )
        assertEquals(0, rows(action.copy(genreIds = listOf(18))).size)
        // Without the rule all three are in the list; with one, a work of unknown genre stays out.
        assertEquals(3, rows(action.copy(genreIds = emptyList())).size)
    }

    @Test
    fun the_cheap_history_rules_filter_on_the_dates_that_exist() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        val now = 1_700_000_000_000L
        // Two films: one watched and rated last week with a note, one untouched.
        personal(id = 1, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `userRating` = 5.0, `review` = 'ملاحظة', " +
                "`watchedAt` = ${now - 3 * day}, `createdAt` = ${now - 10 * day}, `ratedAt` = $now " +
                "WHERE `mediaId` = 1",
        )
        personal(id = 2, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `createdAt` = ${now - 400 * day} WHERE `mediaId` = 2",
        )

        fun ids(params: SmartListQuery.Params) = runBlocking { rows(params).map { it.mediaId } }
        val base = SmartListQuery.Params(scope = SmartListScope.MOVIES, nowMillis = now)

        assertEquals(listOf(1L), ids(base.copy(watchedWithinDays = 30)))
        assertEquals(listOf(1L), ids(base.copy(addedWithinDays = 30)))
        // The old row is the only one with no score of mine (the pair with a ceiling is refused by
        // the domain, so it never reaches a query).
        assertEquals(listOf(2L), ids(base.copy(unratedOnly = true)))
        assertEquals(listOf(1L), ids(base.copy(reviewed = true)))
        assertEquals(listOf(1L), ids(base.copy(maxMyRating = 5.0)))
        assertEquals(emptyList<Long>(), ids(base.copy(maxMyRating = 4.0)))
    }

    @Test
    fun a_series_is_watched_by_its_last_episode_not_only_by_its_completion_date() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        val now = 1_700_000_000_000L
        // A series being followed today: an episode yesterday, no completion date at all.
        personal(id = 30, type = "tv", watched = false)
        episode(show = 30, season = 1, number = 1, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `episodes` SET `watchedAt` = ${now - day} WHERE `showId` = 30",
        )
        // Completed today, last episode sixty days ago: the latest evidence is today.
        personal(id = 31, type = "tv", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `watchedAt` = $now WHERE `mediaId` = 31",
        )
        episode(show = 31, season = 1, number = 1, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `episodes` SET `watchedAt` = ${now - 60 * day} WHERE `showId` = 31",
        )
        // Only evidence is sixty days old.
        personal(id = 32, type = "tv", watched = false)
        episode(show = 32, season = 1, number = 1, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `episodes` SET `watchedAt` = ${now - 60 * day} WHERE `showId` = 32",
        )

        val params = SmartListQuery.Params(
            scope = SmartListScope.SERIES,
            watchedWithinDays = 30,
            nowMillis = now,
        )

        // (16) of the plan: the followed series used to be missed because only `watchedAt` was read.
        assertEquals(setOf(30L, 31L), rows(params).map { it.mediaId }.toSet())
    }

    @Test
    fun several_genres_match_any_of_them_and_never_all_of_them() = runBlocking {
        listOf(1L to "28,12", 2L to "28", 3L to "35", 4L to null).forEach { (id, genres) ->
            browse(label = "a", id = id, date = "2000-01-01", rating = 8.0, stamp = 1)
            db.openHelper.writableDatabase.execSQL(
                "UPDATE `browse_items` SET `genreIds` = ? WHERE `mediaId` = ?",
                arrayOf<Any?>(genres, id),
            )
        }
        val base = SmartListQuery.Params(scope = SmartListScope.MOVIES)

        // «أكشن أو خيال علمي»: a work carrying either one is in, a work carrying both is in once.
        assertEquals(
            setOf(1L, 2L, 3L),
            rows(base.copy(genreIds = listOf(28, 35))).map { it.mediaId }.toSet(),
        )
        assertEquals(listOf(3L), rows(base.copy(genreIds = listOf(35))).map { it.mediaId })
        // A work with no genre list at all never matches a genre rule.
        assertEquals(0, rows(base.copy(genreIds = listOf(18))).size)
        assertEquals(4, rows(base).size)
    }

    @Test
    fun library_membership_separates_what_is_in_the_library_from_what_is_not() = runBlocking {
        browse(label = "a", id = 1, date = "2000-01-01", rating = 8.0, stamp = 1)
        browse(label = "a", id = 2, date = "2000-01-01", rating = 8.0, stamp = 1)
        personal(id = 2, type = "movie", watched = false)
        val base = SmartListQuery.Params(scope = SmartListScope.WORKS)

        assertEquals(listOf(2L), rows(base.copy(inLibrary = true)).map { it.mediaId })
        assertEquals(listOf(1L), rows(base.copy(inLibrary = false)).map { it.mediaId })
        assertEquals(setOf(1L, 2L), rows(base).map { it.mediaId }.toSet())
    }

    @Test
    fun an_episode_is_in_the_library_because_its_show_is() = runBlocking {
        personal(id = 5, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        episode(show = 6, season = 1, number = 1, watched = true)
        val base = SmartListQuery.Params(scope = SmartListScope.EPISODES)

        // Episodes are library-only: the show outside the library never appears.
        assertEquals(listOf(5L), rows(base).map { it.mediaId })
        listOf(true, false).forEach { inLibrary ->
            val error = runCatching { rows(base.copy(inLibrary = inLibrary)) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
    }

    @Test
    fun membership_of_another_list_reads_that_lists_own_rows() = runBlocking {
        list(id = 10)
        browse(label = "a", id = 1, date = "2000-01-01", rating = 8.0, stamp = 1)
        browse(label = "a", id = 2, date = "2000-01-01", rating = 8.0, stamp = 1)
        // The entity's own defaults are Kotlin-side, not SQL-side: a raw insert writes them all.
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `addedAt`, `isLiked`, `reviewed`) " +
                "VALUES (10, 'movie:1', 'movie', 0, 'A', 'poster', 1, 0, 0)",
        )

        assertEquals(
            listOf(1L),
            rows(
                SmartListQuery.Params(scope = SmartListScope.MOVIES, memberOfListId = 10),
            ).map { it.mediaId },
        )
        // The list was deleted: the rule matches nothing rather than everything.
        assertEquals(
            emptyList<Long>(),
            rows(
                SmartListQuery.Params(scope = SmartListScope.MOVIES, memberOfListId = 99),
            ).map { it.mediaId },
        )
    }

    @Test
    fun one_shows_episodes_are_named_by_the_shows_own_id() = runBlocking {
        personal(id = 5, type = "tv", watched = false)
        personal(id = 6, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        episode(show = 5, season = 1, number = 2, watched = false)
        episode(show = 6, season = 1, number = 1, watched = true)

        assertEquals(
            listOf(1, 2),
            rows(
                SmartListQuery.Params(scope = SmartListScope.EPISODES, showId = 5),
            ).map { it.episode },
        )
    }

    @Test
    fun a_show_started_and_not_finished_is_in_progress_and_a_film_never_is() = runBlocking {
        // A series with one watched episode and no completion date: being followed right now.
        personal(id = 5, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        // A completed series: it has episodes, but it is not «being followed».
        personal(id = 6, type = "tv", watched = true)
        episode(show = 6, season = 1, number = 1, watched = true)
        // A film, completed: it can never be in progress.
        browse(label = "a", id = 7, date = "2000-01-01", rating = 8.0, stamp = 1)
        personal(id = 7, type = "movie", watched = true)

        val params = SmartListQuery.Params(
            scope = SmartListScope.WORKS,
            watchState = SmartListWatchState.IN_PROGRESS,
        )

        assertEquals(listOf(5L), rows(params).map { it.mediaId })
    }

    @Test
    fun a_score_written_recently_is_a_window_over_the_rating_date() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        val now = 1_700_000_000_000L
        personal(id = 1, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `ratedAt` = ${now - 3 * day}, `userRating` = 8.0 " +
                "WHERE `mediaId` = 1",
        )
        personal(id = 2, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `ratedAt` = ${now - 90 * day}, `userRating` = 8.0 " +
                "WHERE `mediaId` = 2",
        )
        // A score with no date at all (written by an older build) is never "recent".
        personal(id = 3, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `userRating` = 8.0 WHERE `mediaId` = 3",
        )
        val base = SmartListQuery.Params(scope = SmartListScope.MOVIES, nowMillis = now)

        assertEquals(listOf(1L), rows(base.copy(ratedWithinDays = 30)).map { it.mediaId })
        assertEquals(3, rows(base).size)
    }

    @Test
    fun a_recent_score_on_this_lists_own_row_counts_for_its_window_only() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        val now = 1_700_000_000_000L
        list(id = 9)
        list(id = 10)
        // The library row exists but has no rating date; the score was typed on this list's card.
        personal(id = 1, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`, " +
                "`ratedAt`) VALUES " +
                "(9, 'movie:1', 'movie', 0, 'Work 1', 'POSTER', 8.0, 1, 0, 0, ${now - 3 * day})",
        )
        val base = SmartListQuery.Params(
            scope = SmartListScope.MOVIES,
            ratedWithinDays = 30,
            nowMillis = now,
        )

        assertEquals(listOf(1L), rows(base.copy(excludedListId = 9)).map { it.mediaId })
        // D-J: the score and its date belong to list 9 alone.
        assertEquals(emptyList<Long>(), rows(base.copy(excludedListId = 10)).map { it.mediaId })
        // The row's list also displays the score and its date as the same expression read them.
        val row = rows(base.copy(excludedListId = 9)).single()
        assertEquals(8.0, row.userRating ?: 0.0, 0.0)
        assertEquals(now - 3 * day, row.ratedAt)
    }

    @Test
    fun independent_personal_dimensions_combine_and_negative_shelves_match() = runBlocking {
        // One film: unwatched but on the watchlist, liked, and without a review.
        personal(id = 1, type = "movie", watched = false)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `isInWatchlist` = 1, `isLiked` = 1, `review` = NULL " +
                "WHERE `mediaId` = 1",
        )
        // A second film: watched, outside the watchlist, liked, and with a review.
        personal(id = 2, type = "movie", watched = true)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE `user_media` SET `isInWatchlist` = 0, `isLiked` = 1, `review` = 'ملاحظة' " +
                "WHERE `mediaId` = 2",
        )
        val base = SmartListQuery.Params(scope = SmartListScope.MOVIES)

        assertEquals(
            listOf(1L),
            rows(
                base.copy(
                    watchState = SmartListWatchState.UNWATCHED,
                    inWatchlist = true,
                    liked = true,
                    reviewed = false,
                ),
            ).map { it.mediaId },
        )
        assertEquals(
            listOf(2L),
            rows(base.copy(watchState = SmartListWatchState.WATCHED, inWatchlist = false))
                .map { it.mediaId },
        )
        assertEquals(listOf(2L), rows(base.copy(reviewed = true)).map { it.mediaId })
        // No film is unliked: «لم يعجبني» matches nothing.
        assertEquals(emptyList<Long>(), rows(base.copy(liked = false)).map { it.mediaId })
    }

    @Test
    fun one_season_of_a_show_can_be_named_and_an_unreviewed_episode_matches() = runBlocking {
        personal(id = 5, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        episode(show = 5, season = 1, number = 2, watched = false)
        episode(show = 5, season = 2, number = 1, watched = false)
        val base = SmartListQuery.Params(scope = SmartListScope.EPISODES)

        assertEquals(
            listOf(1, 2),
            rows(base.copy(showId = 5, seasonNumber = 1)).map { it.episode },
        )
        assertEquals(
            listOf(1),
            rows(base.copy(seasonNumber = 2)).map { it.episode },
        )
        // An episode's own review column is what «بلا مراجعة» reads.
        assertEquals(3, rows(base.copy(reviewed = false)).size)
    }

    @Test
    fun characters_read_manual_character_rows_aggregated_by_identity_with_own_row_override() =
        runBlocking {
            list(id = 9)
            list(id = 10)
            list(id = 11)
            personal(id = 5, type = "tv", watched = false)
            // 11 is a smart list: its own materialised row is private to it, never part of the
            // manual-list source; its rating arrives through the own-row override only.
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                    "`needsRepair`, `sourcePayload`, `createdAt`, `updatedAt`) " +
                    "VALUES (11, 6, '{}', 0, NULL, 1, 1)",
            )
            fun character(listId: Long, rating: Double) = db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `subtitle`, `workTitle`, `imagePath`, `imageKind`, `personalRating`, " +
                    "`addedAt`, `isLiked`, `reviewed`) VALUES " +
                    "(?, 'character:1:5', 'character', 0, 'Character A', 'Actor A', 'Show', " +
                    "'/a.jpg', 'PROFILE', ?, 10, 0, 0)",
                arrayOf<Any?>(listId, rating),
            )
            character(9, 7.0)
            character(10, 9.0)
            character(11, 10.5)
            // A character whose work is not in the library is outside this local-only scope.
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `reviewed`) " +
                    "VALUES (9, 'character:2:6', 'character', 1, 'Character B', 'PROFILE', 9.5, 10, 0, 0)",
            )
            val base = SmartListQuery.Params(scope = SmartListScope.CHARACTERS)

            val row = rows(base.copy(minMyRating = 8.0)).single()
            assertEquals("character:1:5", row.itemKey)
            assertEquals("character", row.mediaType)
            assertEquals("Character A", row.title)
            assertEquals("Actor A", row.subtitle)
            assertEquals("Show", row.showTitle)
            assertEquals("PROFILE", row.imageKind)
            // The smart-list row (10.5) is not in the manual source; the manual maximum is 9.0.
            assertEquals(9.0, row.userRating ?: 0.0, 0.0)

            // The smart list 11 sees its own 10.5 override; every other reader sees the manual 10.
            val own = rows(base.copy(excludedListId = 11, minMyRating = 10.5)).single()
            assertEquals(10.5, own.userRating ?: 0.0, 0.0)
            assertEquals(emptyList<Long>(), rows(base.copy(minMyRating = 10.5)).map { it.mediaId })
        }

    @Test
    fun seasons_read_only_manual_seasons_of_library_shows() = runBlocking {
        list(id = 9)
        personal(id = 5, type = "tv", watched = false)
        fun season(key: String, title: String) = db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                "`title`, `imageKind`, `addedAt`, `isLiked`, `reviewed`) " +
                "VALUES (9, ?, 'season', 0, ?, 'POSTER', 10, 0, 0)",
            arrayOf<Any?>(key, title),
        )
        season("tv:5:s1", "Season 1")
        season("tv:6:s1", "Outside library")

        assertEquals(
            listOf("tv:5:s1"),
            rows(SmartListQuery.Params(scope = SmartListScope.SEASONS)).map { it.itemKey },
        )
    }

    @Test
    fun public_rating_sort_orders_works_and_episodes_by_their_public_score() = runBlocking {
        browse(label = "a", id = 1, date = "2000-01-01", rating = 7.0, stamp = 1)
        browse(label = "b", id = 2, date = "2000-01-01", rating = 9.0, stamp = 1)
        assertEquals(
            listOf(2L, 1L),
            rows(
                SmartListQuery.Params(
                    scope = SmartListScope.MOVIES,
                    sort = SmartListSort.PUBLIC_RATING,
                ),
            ).map { it.mediaId },
        )

        personal(id = 5, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        episode(show = 5, season = 1, number = 2, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `external_ids_cache` (`mediaId`, `mediaType`, `imdbId`, `fetchedAt`) " +
                "VALUES (5, 'tv', 'tt5', 1)",
        )
        fun imdb(episode: Int, rating: Double) = db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episode_ratings` (`showImdbId`, `season`, `episode`, `imdbId`, " +
                "`rating`, `fetchedAt`) VALUES ('tt5', 1, ?, 'tt$episode', ?, 1)",
            arrayOf<Any?>(episode, rating),
        )
        imdb(1, 8.0)
        imdb(2, 9.0)
        assertEquals(
            listOf(2, 1),
            rows(
                SmartListQuery.Params(
                    scope = SmartListScope.EPISODES,
                    sort = SmartListSort.PUBLIC_RATING,
                ),
            ).map { it.episode },
        )
    }

    @Test
    fun episode_imdb_range_reads_the_cached_episode_rating_range() = runBlocking {
        personal(id = 5, type = "tv", watched = false)
        episode(show = 5, season = 1, number = 1, watched = true)
        episode(show = 5, season = 1, number = 2, watched = true)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `external_ids_cache` (`mediaId`, `mediaType`, `imdbId`, `fetchedAt`) " +
                "VALUES (5, 'tv', 'tt5', 1)",
        )
        fun imdb(episode: Int, rating: Double) = db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episode_ratings` (`showImdbId`, `season`, `episode`, `imdbId`, " +
                "`rating`, `fetchedAt`) VALUES ('tt5', 1, ?, 'tt$episode', ?, 1)",
            arrayOf<Any?>(episode, rating),
        )
        imdb(1, 9.2)
        imdb(2, 7.8)
        val base = SmartListQuery.Params(scope = SmartListScope.EPISODES)

        assertEquals(
            listOf(1),
            rows(base.copy(minImdb = 9.0, maxImdb = 9.5)).map { it.episode },
        )
        assertEquals(9.2, rows(base.copy(minImdb = 9.0)).single().imdbRating ?: 0.0, 0.0)
        assertEquals(emptyList<Int>(), rows(base.copy(minImdb = 9.5)).map { it.episode })
    }

    private suspend fun rows(params: SmartListQuery.Params) =
        db.smartListDao().readPage(SmartListQuery.page(params))

    private suspend fun preview(params: SmartListQuery.Params): SmartListPreviewRow? =
        db.smartListDao().readPreview(SmartListQuery.preview(params))

    private fun browse(
        label: String,
        id: Long,
        date: String?,
        rating: Double?,
        stamp: Long,
        adult: Boolean = false,
        type: String = "movie",
    ) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO `browse_items` (`label`, `orderIndex`, `mediaId`, `mediaType`, `title`, " +
            "`posterPath`, `backdropPath`, `overview`, `releaseDate`, `imdbRating`, `isAdult`, " +
            "`fetchedAt`) VALUES (?, 0, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?)",
        arrayOf<Any?>(
            label,
            id,
            type,
            if (label == "a") "A" else label,
            "/$id.jpg",
            date,
            rating,
            if (adult) 1L else 0L,
            stamp,
        ),
    )

    private fun personal(
        id: Long,
        type: String,
        watched: Boolean,
    ) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO `user_media` (`mediaId`, `mediaType`, `title`, `posterPath`, `backdropPath`, " +
            "`userRating`, `review`, `isLiked`, `isInWatchlist`, `isWatched`, `isAdult`, " +
            "`createdAt`, `updatedAt`) VALUES (?, ?, ?, NULL, NULL, NULL, NULL, 0, 0, ?, 0, 1, 1)",
        arrayOf<Any?>(id, type, "Work $id", if (watched) 1L else 0L),
    )

    private fun list(id: Long) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `viewMode`, " +
            "`coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
            "VALUES ($id, 'list', 1, $id, 'cards', 'auto', 'relevance', 'all', 1)",
    )

    private fun episode(show: Long, season: Int, number: Int, watched: Boolean) =
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO `episodes` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`) " +
                "VALUES (${number + season * 100}, $show, 'tv', $season, $number, 'E$number', " +
                "${if (watched) 1 else 0}, NULL, NULL, 0)",
        )
}
