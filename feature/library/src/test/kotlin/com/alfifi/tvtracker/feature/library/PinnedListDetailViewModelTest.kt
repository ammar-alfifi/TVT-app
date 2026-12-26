package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PinnedListDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val details = FakeMediaDetailsRepository()
    private val preferences = FakePinnedListPreferences()

    private fun viewModel() = PinnedListDetailViewModel(library, details, preferences)

    @Test
    fun `binding a pinned list streams its rows`() = runTest(testDispatcher) {
        library.watchlist.value = listOf(libraryEntry(mediaId = 1, isInWatchlist = true))

        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)

        assertThat(viewModel.uiState.value.entries.map { it.mediaId }).containsExactly(1L)
        assertThat(viewModel.uiState.value.loading).isFalse()
    }

    @Test
    fun `saving the sheet writes the global rating like and review`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 3, userRating = null)
        library.watchlist.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)

        viewModel.onRatingOpen(entry)
        viewModel.onSavePersonal(rating = 7.5, isLiked = true, review = "  note  ")

        assertThat(details.ratings.single().first.mediaId).isEqualTo(3L)
        assertThat(details.ratings.single().second).isEqualTo(7.5)
        assertThat(details.likes.single().second).isTrue()
        assertThat(details.reviews.single().second).isEqualTo("  note  ")
        assertThat(viewModel.uiState.value.ratingTarget).isNull()
    }

    @Test
    fun `liking a row flips the global like`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 4, isLiked = false)
        library.watchlist.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)

        viewModel.onToggleLike(entry)

        assertThat(details.likes.single().first.mediaId).isEqualTo(4L)
        assertThat(details.likes.single().second).isTrue()
    }

    @Test
    fun `undoing a row like restores the like it replaced`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 11, isLiked = true)
        library.watchlist.value = listOf(entry)
        details.seedPersonal(entry.mediaId, entry.userRating, entry.isLiked, entry.review)
        details.onPersonalWrite = { id, rating, liked, review ->
            library.watchlist.value = library.watchlist.value.map { row ->
                if (row.mediaId == id) {
                    row.copy(userRating = rating, isLiked = liked, review = review)
                } else {
                    row
                }
            }
        }
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)
        val events = mutableListOf<PinnedListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

        viewModel.onToggleLike(entry)

        assertThat(events).containsExactly(
            PinnedListWriteEvent.LikeSaved(
                mediaId = entry.mediaId,
                mediaType = entry.mediaType,
                previousLiked = true,
            ),
        )
        // The fake re-emits like Room: the screen already shows the flipped row.
        assertThat(viewModel.uiState.value.entries.single().isLiked).isFalse()

        viewModel.onUndoLike(entry.mediaId, entry.mediaType, previousLiked = true)

        assertThat(details.likes.map { it.second }).containsExactly(false, true).inOrder()
        assertThat(viewModel.uiState.value.entries.single().isLiked).isTrue()
        collector.cancel()
    }

    @Test
    fun `undoing a sheet save restores the rating like and review it replaced`() =
        runTest(testDispatcher) {
            val entry = libraryEntry(
                mediaId = 12,
                userRating = 6.0,
                isLiked = false,
                review = "قديم",
            )
            library.watchlist.value = listOf(entry)
            details.seedPersonal(entry.mediaId, entry.userRating, entry.isLiked, entry.review)
            details.onPersonalWrite = { id, rating, liked, review ->
                library.watchlist.value = library.watchlist.value.map { row ->
                    if (row.mediaId == id) {
                        row.copy(userRating = rating, isLiked = liked, review = review)
                    } else {
                        row
                    }
                }
            }
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.WATCHLIST)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onRatingOpen(entry)
            viewModel.onSavePersonal(rating = 9.0, isLiked = true, review = "جديد")

            val saved = PinnedListWriteEvent.PersonalSaved(
                media = entry.toSummary(),
                rating = 6.0,
                liked = false,
                review = "قديم",
            )
            assertThat(events).containsExactly(saved)
            assertThat(viewModel.uiState.value.entries.single().userRating).isEqualTo(9.0)

            viewModel.onUndoPersonal(saved)

            // The undo writes the captured snapshot back, not the values the flow now carries.
            assertThat(details.ratings.map { it.second }).containsExactly(9.0, 6.0).inOrder()
            assertThat(details.likes.map { it.second }).containsExactly(true, false).inOrder()
            assertThat(details.reviews.map { it.second }).containsExactly("جديد", "قديم").inOrder()
            val restored = viewModel.uiState.value.entries.single()
            assertThat(restored.userRating).isEqualTo(6.0)
            assertThat(restored.isLiked).isFalse()
            assertThat(restored.review).isEqualTo("قديم")
            collector.cancel()
        }

    @Test
    fun `undoing the first of two sheet saves restores that row and leaves the second save intact`() =
        runTest(testDispatcher) {
            val entryA = libraryEntry(mediaId = 21, userRating = null, isLiked = false, review = null)
            val entryB = libraryEntry(mediaId = 22, userRating = 3.0, isLiked = true, review = "b-old")
            library.watchlist.value = listOf(entryA, entryB)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.WATCHLIST)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onRatingOpen(entryA)
            viewModel.onSavePersonal(rating = 9.0, isLiked = true, review = "a-new")
            viewModel.onRatingOpen(entryB)
            viewModel.onSavePersonal(rating = 8.0, isLiked = false, review = "b-new")
            advanceUntilIdle()

            val savedA = PinnedListWriteEvent.PersonalSaved(
                media = entryA.toSummary(),
                rating = null,
                liked = false,
                review = null,
            )
            val savedB = PinnedListWriteEvent.PersonalSaved(
                media = entryB.toSummary(),
                rating = 3.0,
                liked = true,
                review = "b-old",
            )
            assertThat(events).containsExactly(savedA, savedB).inOrder()

            // The undo tap on the first snackbar, shown while the second save already landed.
            viewModel.onUndoPersonal(savedA)
            advanceUntilIdle()

            assertThat(details.ratings.filter { it.first.mediaId == 21L }.map { it.second })
                .containsExactly(9.0, null).inOrder()
            assertThat(details.likes.filter { it.first.mediaId == 21L }.map { it.second })
                .containsExactly(true, false).inOrder()
            assertThat(details.reviews.filter { it.first.mediaId == 21L }.map { it.second })
                .containsExactly("a-new", null).inOrder()
            // B keeps exactly its saved values: no undo write ever touched it.
            assertThat(details.ratings.filter { it.first.mediaId == 22L }.map { it.second })
                .containsExactly(8.0)
            assertThat(details.likes.filter { it.first.mediaId == 22L }.map { it.second })
                .containsExactly(false)
            assertThat(details.reviews.filter { it.first.mediaId == 22L }.map { it.second })
                .containsExactly("b-new")
            collector.cancel()
        }

    @Test
    fun `undoing the second of two sheet saves restores that row and leaves the first save intact`() =
        runTest(testDispatcher) {
            val entryA = libraryEntry(mediaId = 23, userRating = 5.0, isLiked = false, review = "a-old")
            val entryB = libraryEntry(mediaId = 24, userRating = null, isLiked = true, review = null)
            library.watchlist.value = listOf(entryA, entryB)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.WATCHLIST)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onRatingOpen(entryA)
            viewModel.onSavePersonal(rating = 9.0, isLiked = true, review = "a-new")
            viewModel.onRatingOpen(entryB)
            viewModel.onSavePersonal(rating = 8.0, isLiked = false, review = "b-new")
            advanceUntilIdle()

            val savedB = PinnedListWriteEvent.PersonalSaved(
                media = entryB.toSummary(),
                rating = null,
                liked = true,
                review = null,
            )
            assertThat(events).hasSize(2)
            assertThat(events.last()).isEqualTo(savedB)

            viewModel.onUndoPersonal(savedB)
            advanceUntilIdle()

            assertThat(details.ratings.filter { it.first.mediaId == 24L }.map { it.second })
                .containsExactly(8.0, null).inOrder()
            assertThat(details.likes.filter { it.first.mediaId == 24L }.map { it.second })
                .containsExactly(false, true).inOrder()
            assertThat(details.reviews.filter { it.first.mediaId == 24L }.map { it.second })
                .containsExactly("b-new", null).inOrder()
            // A keeps exactly its saved values: undoing B never rewound A.
            assertThat(details.ratings.filter { it.first.mediaId == 23L }.map { it.second })
                .containsExactly(9.0)
            assertThat(details.likes.filter { it.first.mediaId == 23L }.map { it.second })
                .containsExactly(true)
            assertThat(details.reviews.filter { it.first.mediaId == 23L }.map { it.second })
                .containsExactly("a-new")
            collector.cancel()
        }

    @Test
    fun `removing from the watchlist clears its flag`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 5, isInWatchlist = true)
        library.watchlist.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)

        viewModel.onRemoveRequest(entry)
        viewModel.onRemoveConfirm()

        assertThat(details.watchlistWrites.single().first.mediaId).isEqualTo(5L)
        assertThat(details.watchlistWrites.single().second).isFalse()
        assertThat(viewModel.uiState.value.feedback)
            .isEqualTo(PinnedListFeedback.Removed(entry.title))
    }

    @Test
    fun `removing from watched clears the watched flag`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 6, isWatched = true)
        library.watched.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHED)

        viewModel.onRemoveRequest(entry)
        viewModel.onRemoveConfirm()

        assertThat(details.watchedWrites.single().first.mediaId).isEqualTo(6L)
        assertThat(details.watchedWrites.single().second).isFalse()
    }

    @Test
    fun `removing from rated clears the rating only`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 7, userRating = 8.0)
        library.rated.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED)

        viewModel.onRemoveRequest(entry)
        viewModel.onRemoveConfirm()

        assertThat(details.ratings.single().first.mediaId).isEqualTo(7L)
        assertThat(details.ratings.single().second).isNull()
        assertThat(details.watchedWrites).isEmpty()
    }

    @Test
    fun `a failed removal reports the failure instead of announcing it removed`() =
        runTest(testDispatcher) {
            val entry = libraryEntry(mediaId = 7, userRating = 8.0)
            library.rated.value = listOf(entry)
            details.failWrites = true
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED)

            viewModel.onRemoveRequest(entry)
            viewModel.onRemoveConfirm()

            assertThat(details.ratings).isEmpty()
            assertThat(viewModel.uiState.value.feedback)
                .isEqualTo(PinnedListFeedback.WriteFailed)
        }

    @Test
    fun `a failed like flip never announces a saved like`() = runTest(testDispatcher) {
        val entry = libraryEntry(mediaId = 4, isLiked = false)
        library.watchlist.value = listOf(entry)
        details.failWrites = true
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)
        val events = mutableListOf<PinnedListWriteEvent>()
        val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

        viewModel.onToggleLike(entry)

        assertThat(details.likes).isEmpty()
        assertThat(events).isEmpty()
        assertThat(viewModel.uiState.value.feedback)
            .isEqualTo(PinnedListFeedback.WriteFailed)
        collector.cancel()
    }

    @Test
    fun `the view mode starts as rich rows and the toggle persists the grid`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.WATCHLIST)

            assertThat(viewModel.uiState.value.viewMode).isEqualTo(PinnedListViewMode.ROWS)

            viewModel.onViewModeToggle()

            assertThat(viewModel.uiState.value.viewMode).isEqualTo(PinnedListViewMode.GRID)
            assertThat(preferences.writes).containsExactly(PinnedListViewMode.GRID)
        }

    @Test
    fun `kind filter and rating sort reorder the rows without another query`() =
        runTest(testDispatcher) {
            library.rated.value = listOf(
                libraryEntry(mediaId = 1, userRating = 3.0, updatedAt = 10L),
                libraryEntry(mediaId = 2, mediaType = "tv", userRating = 9.0, updatedAt = 30L),
                libraryEntry(mediaId = 3, userRating = 6.0, updatedAt = 20L),
            )
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED)

            viewModel.onSort(PinnedSort.HIGHEST)
            assertThat(viewModel.uiState.value.visible.map { it.mediaId })
                .containsExactly(2L, 3L, 1L).inOrder()

            viewModel.onKindFilter(LibraryKindFilter.MOVIES)
            assertThat(viewModel.uiState.value.visible.map { it.mediaId })
                .containsExactly(3L, 1L).inOrder()
        }

    @Test
    fun `anime category separates series from films for the library filters`() =
        runTest(testDispatcher) {
            library.rated.value = listOf(
                libraryEntry(mediaId = 1, mediaType = "movie", userRating = 8.0),
                libraryEntry(mediaId = 2, mediaType = "tv", userRating = 7.0),
                libraryEntry(
                    mediaId = 3,
                    mediaType = "tv",
                    userRating = 9.0,
                    genreIds = listOf(16),
                    originCountries = listOf("JP"),
                    originalLanguage = "ja",
                ),
                libraryEntry(
                    mediaId = 4,
                    mediaType = "movie",
                    userRating = 6.0,
                    genreIds = listOf(16),
                    originCountries = listOf("JP"),
                    originalLanguage = "ja",
                ),
            )
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED)

            assertThat(viewModel.uiState.value.ratedAnimeCount).isEqualTo(1)
            assertThat(viewModel.uiState.value.ratedSeriesCount).isEqualTo(1)
            assertThat(viewModel.uiState.value.ratedFilmCount).isEqualTo(2)

            viewModel.bind(PinnedListKind.RATED, RatedCategory.ANIME)
            assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(3L)

            viewModel.bind(PinnedListKind.RATED, RatedCategory.SERIES)
            assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(2L)

            viewModel.bind(PinnedListKind.RATED, RatedCategory.FILMS)
            assertThat(viewModel.uiState.value.visible.map { it.mediaId })
                .containsExactly(1L, 4L).inOrder()
        }

    @Test
    fun `opening the episodes category streams scored episodes`() = runTest(testDispatcher) {
        val newer = ratedEpisode(season = 1, episode = 1, rating = 9.0, ratedAt = 300L)
        val older = ratedEpisode(season = 1, episode = 2, rating = 6.0, ratedAt = 100L)
        library.ratedEpisodes.value = listOf(older, newer)
        val viewModel = viewModel()

        viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)

        val state = viewModel.uiState.value
        assertThat(state.ratedCategory).isEqualTo(RatedCategory.EPISODES)
        assertThat(state.isRated).isTrue()
        assertThat(state.episodesLoading).isFalse()
        assertThat(state.visibleEpisodes.map { it.rating }).containsExactly(9.0, 6.0).inOrder()
    }

    @Test
    fun `episode ratings sort by score as well as by recency`() = runTest(testDispatcher) {
        library.ratedEpisodes.value = listOf(
            ratedEpisode(season = 1, episode = 1, rating = 4.0, ratedAt = 300L),
            ratedEpisode(season = 1, episode = 2, rating = 9.0, ratedAt = 100L),
        )
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)

        viewModel.onSort(PinnedSort.HIGHEST)

        assertThat(viewModel.uiState.value.visibleEpisodes.map { it.rating })
            .containsExactly(9.0, 4.0).inOrder()
    }

    @Test
    fun `saving an episode sheet writes the episode record`() = runTest(testDispatcher) {
        val episode = ratedEpisode(season = 2, episode = 5, rating = 7.0)
        library.ratedEpisodes.value = listOf(episode)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)

        viewModel.onEpisodeRatingOpen(episode)
        viewModel.onSaveEpisodePersonal(rating = 9.5, isLiked = true, review = "great")

        val write = details.episodeFeedback.single()
        assertThat(write.showId).isEqualTo(episode.showId)
        assertThat(write.season).isEqualTo(2)
        assertThat(write.episode).isEqualTo(5)
        assertThat(write.rating).isEqualTo(9.5)
        assertThat(write.isLiked).isTrue()
        assertThat(write.review).isEqualTo("great")
        assertThat(viewModel.uiState.value.ratingTargetEpisode).isNull()
    }

    @Test
    fun `saving an episode sheet offers undo with the values it replaced`() =
        runTest(testDispatcher) {
            val episode = ratedEpisode(season = 2, episode = 5, rating = null)
            library.ratedEpisodes.value = listOf(episode)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onEpisodeRatingOpen(episode)
            viewModel.onSaveEpisodePersonal(rating = 9.5, isLiked = true, review = "جديدة")

            val saved = PinnedListWriteEvent.EpisodePersonalSaved(
                episode = episode,
                rating = null,
                liked = false,
                review = null,
            )
            assertThat(events).containsExactly(saved)
            assertThat(viewModel.uiState.value.ratingTargetEpisode).isNull()

            viewModel.onUndoEpisodePersonal(saved)

            // The undo puts the exact snapshot back through the same write: unrated, unliked,
            // no review.
            val writes = details.episodeFeedback
            assertThat(writes).hasSize(2)
            assertThat(writes.first().rating).isEqualTo(9.5)
            assertThat(writes.last().rating).isNull()
            assertThat(writes.last().isLiked).isFalse()
            assertThat(writes.last().review).isNull()
            collector.cancel()
        }

    @Test
    fun `undoing the first of two episode saves restores it and leaves the second intact`() =
        runTest(testDispatcher) {
            val episodeA = ratedEpisode(
                season = 1,
                episode = 1,
                rating = 4.0,
                isLiked = true,
                review = "a-old",
            )
            val episodeB = ratedEpisode(
                season = 1,
                episode = 2,
                rating = null,
                isLiked = false,
                review = null,
            )
            library.ratedEpisodes.value = listOf(episodeA, episodeB)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onEpisodeRatingOpen(episodeA)
            viewModel.onSaveEpisodePersonal(rating = 9.0, isLiked = false, review = "a-new")
            viewModel.onEpisodeRatingOpen(episodeB)
            viewModel.onSaveEpisodePersonal(rating = 8.0, isLiked = true, review = "b-new")
            advanceUntilIdle()

            val savedA = PinnedListWriteEvent.EpisodePersonalSaved(
                episode = episodeA,
                rating = 4.0,
                liked = true,
                review = "a-old",
            )
            val savedB = PinnedListWriteEvent.EpisodePersonalSaved(
                episode = episodeB,
                rating = null,
                liked = false,
                review = null,
            )
            assertThat(events).containsExactly(savedA, savedB).inOrder()

            // The undo tap on the first snackbar, shown while the second save already landed.
            viewModel.onUndoEpisodePersonal(savedA)
            advanceUntilIdle()

            val writesA = details.episodeFeedback.filter { it.episode == 1 }
            assertThat(writesA.map { it.rating }).containsExactly(9.0, 4.0).inOrder()
            assertThat(writesA.map { it.isLiked }).containsExactly(false, true).inOrder()
            assertThat(writesA.map { it.review }).containsExactly("a-new", "a-old").inOrder()
            // B keeps exactly its saved values: no undo write ever touched it.
            val writesB = details.episodeFeedback.filter { it.episode == 2 }
            assertThat(writesB.map { it.rating }).containsExactly(8.0)
            assertThat(writesB.map { it.isLiked }).containsExactly(true)
            assertThat(writesB.map { it.review }).containsExactly("b-new")
            collector.cancel()
        }

    @Test
    fun `undoing the second of two episode saves restores it and leaves the first intact`() =
        runTest(testDispatcher) {
            val episodeA = ratedEpisode(
                season = 1,
                episode = 1,
                rating = null,
                isLiked = false,
                review = null,
            )
            val episodeB = ratedEpisode(
                season = 1,
                episode = 2,
                rating = 3.0,
                isLiked = true,
                review = "b-old",
            )
            library.ratedEpisodes.value = listOf(episodeA, episodeB)
            val viewModel = viewModel()
            viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)
            val events = mutableListOf<PinnedListWriteEvent>()
            val collector = launch(testDispatcher) { viewModel.writeEvents.toList(events) }

            viewModel.onEpisodeRatingOpen(episodeA)
            viewModel.onSaveEpisodePersonal(rating = 9.0, isLiked = true, review = "a-new")
            viewModel.onEpisodeRatingOpen(episodeB)
            viewModel.onSaveEpisodePersonal(rating = 8.0, isLiked = false, review = "b-new")
            advanceUntilIdle()

            val savedB = PinnedListWriteEvent.EpisodePersonalSaved(
                episode = episodeB,
                rating = 3.0,
                liked = true,
                review = "b-old",
            )
            assertThat(events).hasSize(2)
            assertThat(events.last()).isEqualTo(savedB)

            viewModel.onUndoEpisodePersonal(savedB)
            advanceUntilIdle()

            val writesB = details.episodeFeedback.filter { it.episode == 2 }
            assertThat(writesB.map { it.rating }).containsExactly(8.0, 3.0).inOrder()
            assertThat(writesB.map { it.isLiked }).containsExactly(false, true).inOrder()
            assertThat(writesB.map { it.review }).containsExactly("b-new", "b-old").inOrder()
            // A keeps exactly its saved values: undoing B never rewound A.
            val writesA = details.episodeFeedback.filter { it.episode == 1 }
            assertThat(writesA.map { it.rating }).containsExactly(9.0)
            assertThat(writesA.map { it.isLiked }).containsExactly(true)
            assertThat(writesA.map { it.review }).containsExactly("a-new")
            collector.cancel()
        }

    @Test
    fun `clearing an episode rating keeps its like and review`() = runTest(testDispatcher) {
        val episode = ratedEpisode(rating = 7.0, isLiked = true, review = "kept")
        library.ratedEpisodes.value = listOf(episode)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.RATED, RatedCategory.EPISODES)

        viewModel.onEpisodeRemoveRequest(episode)
        viewModel.onEpisodeRemoveConfirm()

        val write = details.episodeFeedback.single()
        assertThat(write.rating).isNull()
        assertThat(write.isLiked).isTrue()
        assertThat(write.review).isEqualTo("kept")
        assertThat(viewModel.uiState.value.feedback).isEqualTo(PinnedListFeedback.EpisodeRemoved)
    }

    @Test
    fun `the ratings hub counts each category separately`() = runTest(testDispatcher) {
        library.rated.value = listOf(
            libraryEntry(mediaId = 1, mediaType = "movie", userRating = 8.0),
            libraryEntry(mediaId = 2, mediaType = "tv", userRating = 7.0),
            libraryEntry(mediaId = 3, mediaType = "movie", userRating = 9.0),
        )
        library.ratedEpisodes.value = listOf(
            ratedEpisode(season = 1, episode = 1),
            ratedEpisode(season = 1, episode = 2),
        )
        val viewModel = viewModel()

        viewModel.bind(PinnedListKind.RATED)

        val state = viewModel.uiState.value
        assertThat(state.isRatedHub).isTrue()
        assertThat(state.ratedFilmCount).isEqualTo(2)
        assertThat(state.ratedSeriesCount).isEqualTo(1)
        assertThat(state.ratedEpisodeCount).isEqualTo(2)
        assertThat(state.ratedTotal).isEqualTo(5)
    }

    @Test
    fun `a rated category only holds its own media kind`() = runTest(testDispatcher) {
        library.rated.value = listOf(
            libraryEntry(mediaId = 1, mediaType = "movie", userRating = 8.0),
            libraryEntry(mediaId = 2, mediaType = "tv", userRating = 7.0),
        )
        val viewModel = viewModel()

        viewModel.bind(PinnedListKind.RATED, RatedCategory.FILMS)

        assertThat(viewModel.uiState.value.isRatedHub).isFalse()
        assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(1L)

        viewModel.bind(PinnedListKind.RATED, RatedCategory.SERIES)

        assertThat(viewModel.uiState.value.visible.map { it.mediaId }).containsExactly(2L)
    }

    @Test
    fun `the rich rows carry the global personal state`() = runTest(testDispatcher) {
        val entry = libraryEntry(
            mediaId = 8,
            userRating = 4.5,
            isLiked = true,
            review = "ملاحظة",
        )
        library.watchlist.value = listOf(entry)
        val viewModel = viewModel()
        viewModel.bind(PinnedListKind.WATCHLIST)

        val row = viewModel.uiState.value.rows.single()

        assertThat(row.itemKey).isEqualTo(entry.key)
        assertThat(row.personalRating).isEqualTo(4.5)
        assertThat(row.isLiked).isTrue()
        assertThat(row.review).isEqualTo("ملاحظة")
    }
}
