package com.alfifi.tvtracker.feature.details

import app.cash.turbine.test
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.EpisodeRatingPromptSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ExternalIds
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.testing.fake.FakeAppPreferencesSource
import com.alfifi.tvtracker.core.testing.fake.FakeContentFilterSettings
import com.alfifi.tvtracker.core.testing.fake.FakeRatingsRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass") // One ViewModel's whole contract; its fakes are private to this file.
class DetailsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeDetailsRepository()
    private val ratings = FakeRatingsRepository()
    private val contentFilter = FakeContentFilterSettings()
    private val customPosters = FakeCustomPosterRepository()
    private val posterFiles = FakePosterFileStore()
    private val imageChoices = FakeImageChoicesRepository()
    private val ratingPrompts = FakeEpisodeRatingPromptSettings()
    private val appPreferences = FakeAppPreferencesSource()
    private val spoilerProtection = FakeSpoilerProtection()

    private fun viewModel() = DetailsViewModel(
        repository,
        ratings,
        contentFilter,
        customPosters,
        posterFiles,
        imageChoices,
        ratingPrompts,
        appPreferences,
        spoilerProtection,
        spoilerProtection,
        // A fixed clock: «mark the season with today's date» must be a decision of the test.
        Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `loads the cached details and clears loading`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        assertThat(viewModel.uiState.value.details).isNotNull()
        assertThat(viewModel.uiState.value.loading).isFalse()
        assertThat(viewModel.uiState.value.error).isFalse()
    }

    @Test
    fun `reports an error when there is no cache and the refresh fails`() = runTest(testDispatcher) {
        repository.refreshResult = null

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        assertThat(viewModel.uiState.value.details).isNull()
        assertThat(viewModel.uiState.value.error).isTrue()
    }

    @Test
    fun `watchlist toggle writes through`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onToggleWatchlist()

        assertThat(repository.watchlistCalls).containsExactly(MEDIA_ID to true)
    }

    @Test
    fun `a watchlist toggle is confirmed and its undo restores the flag`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.titleEvents.test {
                viewModel.onToggleWatchlist()
                assertThat(awaitItem())
                    .isEqualTo(DetailsViewModel.TitleEvent.WatchlistChanged(previous = false))
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.onUndoWatchlist(previous = false)

            assertThat(repository.watchlistCalls)
                .containsExactly(MEDIA_ID to true, MEDIA_ID to false)
                .inOrder()
        }

    @Test
    fun `a failing watchlist write is reported instead of passing silently`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            repository.failWatchlist = true
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.titleEvents.test {
                viewModel.onToggleWatchlist()
                assertThat(awaitItem()).isEqualTo(DetailsViewModel.TitleEvent.Failed)
                cancelAndIgnoreRemainingEvents()
            }

            assertThat(repository.watchlistCalls).isEmpty()
        }

    @Test
    fun `the title sheet saves rating, favorite and review in one record`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.onOpenTitleRating()
            assertThat(viewModel.uiState.value.titleRatingOpen).isTrue()

            viewModel.onSaveTitleFeedback(4.0, isLiked = true, review = "رائع")

            assertThat(repository.ratingCalls).containsExactly(4.0)
            assertThat(repository.likedCalls).containsExactly(MEDIA_ID to true)
            assertThat(repository.reviewCalls).containsExactly("رائع")
            assertThat(viewModel.uiState.value.titleRatingOpen).isFalse()
        }

    @Test
    fun `undoing the title sheet restores the rating like and review it replaced`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            repository.seedUserState(
                UserMediaState(
                    mediaId = MEDIA_ID,
                    mediaType = MEDIA_TYPE,
                    userRating = 5.0,
                    review = "قديم",
                    isLiked = false,
                    isInWatchlist = false,
                ),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.episodeEvents.test {
                viewModel.onSaveTitleFeedback(9.0, isLiked = true, review = "جديد")
                assertThat(awaitItem()).isEqualTo(
                    DetailsViewModel.EpisodeEvent.TitleFeedbackSaved(
                        previousRating = 5.0,
                        previousLiked = false,
                        previousReview = "قديم",
                    ),
                )
                cancelAndIgnoreRemainingEvents()
            }
            // The fake re-emits after each write, like Room: the screen already shows the new row.
            assertThat(viewModel.uiState.value.userRating).isEqualTo(9.0)
            assertThat(viewModel.uiState.value.liked).isTrue()

            viewModel.onUndoTitleFeedback()

            // The undo writes the captured snapshot back, not the values the flow now carries.
            assertThat(repository.ratingCalls).containsExactly(9.0, 5.0).inOrder()
            assertThat(repository.likedCalls)
                .containsExactly(MEDIA_ID to true, MEDIA_ID to false).inOrder()
            assertThat(repository.reviewCalls).containsExactly("جديد", "قديم").inOrder()
            assertThat(viewModel.uiState.value.userRating).isEqualTo(5.0)
            assertThat(viewModel.uiState.value.liked).isFalse()
            assertThat(viewModel.uiState.value.userState?.review).isEqualTo("قديم")
        }

    @Test
    fun `undoing the title sheet keeps a field that moved again after the save`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            repository.seedUserState(
                UserMediaState(
                    mediaId = MEDIA_ID,
                    mediaType = MEDIA_TYPE,
                    userRating = 5.0,
                    review = "قديم",
                    isLiked = false,
                    isInWatchlist = false,
                ),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.onSaveTitleFeedback(9.0, isLiked = true, review = "جديد")
            advanceUntilIdle()

            // A newer review lands after the sheet saved (another surface wrote it): the
            // undo must restore rating/like but leave this newer review alone.
            repository.seedUserState(
                UserMediaState(
                    mediaId = MEDIA_ID,
                    mediaType = MEDIA_TYPE,
                    userRating = 9.0,
                    review = "أحدث",
                    isLiked = true,
                    isInWatchlist = false,
                ),
            )
            advanceUntilIdle()

            viewModel.onUndoTitleFeedback()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.userState?.review).isEqualTo("أحدث")
            assertThat(viewModel.uiState.value.userRating).isEqualTo(5.0)
            assertThat(viewModel.uiState.value.liked).isFalse()
        }

    @Test
    fun `dismissing the title sheet writes nothing`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onOpenTitleRating()
        viewModel.onDismissTitleRating()

        assertThat(viewModel.uiState.value.titleRatingOpen).isFalse()
        assertThat(repository.ratingCalls).isEmpty()
        assertThat(repository.likedCalls).isEmpty()
        assertThat(repository.reviewCalls).isEmpty()
    }

    @Test
    fun `watched toggle writes the title-level flag`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onToggleWatchStatus()

        assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
    }

    @Test
    fun `undoing a watched toggle restores the flag and its date`() =
        runTest(testDispatcher) {
            repository.refreshResult = movieDetails()
            repository.seedUserState(
                UserMediaState(
                    mediaId = MEDIA_ID,
                    mediaType = MEDIA_TYPE,
                    userRating = null,
                    review = null,
                    isLiked = false,
                    isInWatchlist = false,
                    isWatched = true,
                    watchedAt = OLD_WATCH_DATE,
                ),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE, MEDIA_ID)

            viewModel.titleEvents.test {
                viewModel.onToggleWatchStatus()
                assertThat(awaitItem()).isEqualTo(
                    DetailsViewModel.TitleEvent.WatchStatusChanged(
                        previousWatched = true,
                        previousWatchedAt = OLD_WATCH_DATE,
                    ),
                )
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.onUndoWatchStatus(previousWatched = true, previousWatchedAt = OLD_WATCH_DATE)

            // The undo writes the captured snapshot back, not a fresh «now» stamp.
            assertThat(repository.watchedCalls)
                .containsExactly(MEDIA_ID to false, MEDIA_ID to true)
                .inOrder()
            assertThat(repository.watchedAtCalls).containsExactly(null, OLD_WATCH_DATE).inOrder()
        }

    @Test
    fun `an episode date move is confirmed and its undo restores the old date`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(
                EpisodeWatchState(
                    seasonNumber = 1,
                    episodeNumber = 2,
                    isWatched = true,
                    userRating = null,
                    watchedAt = OLD_WATCH_DATE,
                ),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.titleEvents.test {
                viewModel.onEpisodeWatchDate(episodeTwo(), COMPLETION_DATE)
                assertThat(awaitItem()).isEqualTo(
                    DetailsViewModel.TitleEvent.EpisodeWatchDateChanged(
                        episode = episodeTwo(),
                        previousWatchedAt = OLD_WATCH_DATE,
                    ),
                )
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.onUndoEpisodeWatchDate(episodeTwo(), OLD_WATCH_DATE)

            // The undo writes the captured date back, not a fresh «today» stamp.
            assertThat(repository.episodeWatchedAtCalls)
                .containsExactly(COMPLETION_DATE, OLD_WATCH_DATE)
                .inOrder()
        }

    @Test
    fun `a failing episode date move is reported instead of passing silently`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.failWrites = true
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.titleEvents.test {
                viewModel.onEpisodeWatchDate(episodeTwo(), COMPLETION_DATE)
                assertThat(awaitItem()).isEqualTo(DetailsViewModel.TitleEvent.Failed)
                cancelAndIgnoreRemainingEvents()
            }

            assertThat(repository.episodeWatchedCalls).isEmpty()
        }

    @Test
    fun `episode watched toggle writes through with the flipped value`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        val episode = EpisodeItem(
            episodeId = 55,
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Episode 2",
            overview = null,
            stillPath = "/still-2.jpg",
            airDate = null,
            runtime = null,
        )
        viewModel.onToggleEpisodeWatch(episode)

        assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
        assertThat(repository.episodeSeasonTotals).containsExactly(SEASON_EPISODE_COUNT)
        assertThat(repository.rememberedTitles).containsExactly(MEDIA_ID)
        // The profile shows an episode's own still, so the write has to carry it.
        assertThat(repository.episodeStillCalls).containsExactly("/still-2.jpg")
    }

    @Test
    fun `marking an episode watched asks for a rating`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        val episode = episodeTwo()

        viewModel.onToggleEpisodeWatch(episode)

        assertThat(viewModel.uiState.value.ratingSheetEpisode).isEqualTo(episode)
    }

    @Test
    fun `saving an episode rating is confirmed and can be undone`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.episodeEvents.test {
            viewModel.onSaveEpisodeFeedback(episodeTwo(), rating = 8.5, isLiked = true, review = "جيد")
            assertThat(awaitItem())
                .isEqualTo(DetailsViewModel.EpisodeEvent.FeedbackSaved(undoable = true))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repository.episodeFeedbackCalls)
            .containsExactly(EpisodeFeedback(1, 2, 8.5, isLiked = true, review = "جيد"))

        viewModel.onUndoEpisodeFeedback()

        // The row had no rating before, so undo clears all three values.
        assertThat(repository.episodeFeedbackCalls)
            .containsExactly(
                EpisodeFeedback(1, 2, 8.5, isLiked = true, review = "جيد"),
                EpisodeFeedback(1, 2, null, isLiked = false, review = null),
            ).inOrder()
    }

    @Test
    fun `a failing rating save is reported instead of taking the screen down`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.failFeedback = true
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.episodeEvents.test {
                viewModel.onSaveEpisodeFeedback(episodeTwo(), rating = 9.0, isLiked = false, review = null)
                assertThat(awaitItem()).isEqualTo(DetailsViewModel.EpisodeEvent.Failed)
                cancelAndIgnoreRemainingEvents()
            }

            assertThat(repository.episodeFeedbackCalls).isEmpty()
        }

    @Test
    fun `dismissing the rating prompt still acknowledges the watch`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onToggleEpisodeWatch(episodeTwo())
        assertThat(viewModel.uiState.value.ratingSheetEpisode).isNotNull()

        viewModel.episodeEvents.test {
            viewModel.onDismissRatingSheet()
            val acknowledged = awaitItem() as DetailsViewModel.EpisodeEvent.Changed
            assertThat(acknowledged.season).isEqualTo(1)
            assertThat(acknowledged.episode).isEqualTo(2)
            assertThat(acknowledged.write?.marks?.single()?.number).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an episode write can be undone from the snackbar`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        ratingPrompts.enabled = false
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.episodeEvents.test {
            viewModel.onToggleEpisodeWatch(episodeTwo())
            val changed = awaitItem() as DetailsViewModel.EpisodeEvent.Changed
            assertThat(changed.episode).isEqualTo(2)
            assertThat(changed.write?.watched).isTrue()
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.onUndoEpisodeWrite()

        assertThat(repository.episodeWatchedCalls)
            .containsExactly(Triple(1, 2, true), Triple(1, 2, false))
            .inOrder()
        assertThat(repository.watchedCalls).isEmpty()
    }

    @Test
    fun `undoing an episode mark keeps the series watched flag`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.seedUserState(
            UserMediaState(
                mediaId = MEDIA_ID,
                mediaType = MEDIA_TYPE_TV,
                userRating = null,
                review = null,
                isLiked = false,
                isInWatchlist = false,
                isWatched = true,
                watchedAt = OLD_WATCH_DATE,
            ),
        )
        ratingPrompts.enabled = false
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.episodeEvents.test {
            viewModel.onToggleEpisodeWatch(episodeTwo())
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.onUndoEpisodeWrite()

        assertThat(repository.episodeWatchedCalls)
            .containsExactly(Triple(1, 2, true), Triple(1, 2, false))
            .inOrder()
        assertThat(repository.watchedCalls).isEmpty()
    }

    @Test
    fun `the rating sheet is the acknowledgement, so no snackbar competes with it`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.episodeEvents.test {
                viewModel.onToggleEpisodeWatch(episodeTwo())
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }

            assertThat(viewModel.uiState.value.ratingSheetEpisode).isEqualTo(episodeTwo())
        }

    @Test
    fun `a failing episode write is reported and the screen stays up`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.failWrites = true
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.episodeEvents.test {
            viewModel.onToggleEpisodeWatch(episodeTwo())
            assertThat(awaitItem()).isEqualTo(DetailsViewModel.EpisodeEvent.Failed)
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(repository.episodeWatchedCalls).isEmpty()
        assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
    }

    @Test
    fun `no next-up card for a series nobody started`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        // Season 1 is already on screen; offering its first episode would say nothing new.
        assertThat(viewModel.uiState.value.nextUp).isNull()
    }

    @Test
    fun `the next-up card names the episode after the last one watched`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(
                EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.nextUp).isEqualTo(
                NextUp(seasonNumber = 1, episodeNumber = 2, episodeName = "Episode 2"),
            )
        }

    @Test
    fun `the next-up card resumes at the hole the user left`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            EpisodeWatchState(1, 2, isWatched = true, userRating = null),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(viewModel.uiState.value.nextUp?.episodeNumber).isEqualTo(3)
    }

    @Test
    fun `marking the next episode writes that episode alone`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(1, 1, isWatched = true, userRating = null),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onMarkNextEpisode()

        assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
    }

    @Test
    fun `marking the next episode asks for a rating like the row does`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(1, 1, isWatched = true, userRating = null),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onMarkNextEpisode()

        // The card is a shortcut for the tap, not for the judgement that follows it.
        assertThat(viewModel.uiState.value.ratingSheetEpisode?.episodeNumber).isEqualTo(2)
    }

    @Test
    fun `watching up to the finale completes the series`() = runTest(testDispatcher) {
        // Four episodes in the show, so the finale is the last of them.
        repository.refreshResult = seriesDetails().copy(
            numberOfEpisodes = SEASON_EPISODE_COUNT * 2,
            seasons = listOf(
                seasonSummary(number = 1, episodes = SEASON_EPISODE_COUNT),
                seasonSummary(number = 2, episodes = SEASON_EPISODE_COUNT),
            ),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onWatchUntil(
            EpisodeItem(
                episodeId = 202,
                seasonNumber = 2,
                episodeNumber = 2,
                name = "Episode 2",
                overview = null,
                stillPath = null,
                airDate = null,
                runtime = null,
            ),
        )

        assertThat(repository.episodeWatchedCalls).hasSize(4)
        assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
    }

    @Test
    fun `a failing series-completion check still confirms the episode write`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            ratingPrompts.enabled = false
            repository.failCompleteIfAllWatched = true
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.episodeEvents.test {
                viewModel.onToggleEpisodeWatch(episodeTwo())
                val changed = awaitItem() as DetailsViewModel.EpisodeEvent.Changed
                assertThat(changed.episode).isEqualTo(2)
                assertThat(changed.watched).isTrue()
                assertThat(changed.write).isNotNull()
                cancelAndIgnoreRemainingEvents()
            }

            // The write itself landed; only the best-effort completion follow-up failed.
            assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
            assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
        }

    @Test
    fun `a failing prompt-settings read still confirms the episode write`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            ratingPrompts.failReads = true
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.episodeEvents.test {
                viewModel.onToggleEpisodeWatch(episodeTwo())
                val changed = awaitItem() as DetailsViewModel.EpisodeEvent.Changed
                assertThat(changed.episode).isEqualTo(2)
                assertThat(changed.watched).isTrue()
                assertThat(changed.write).isNotNull()
                cancelAndIgnoreRemainingEvents()
            }

            assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
            // The unreadable setting counts as «not enabled»: no sheet, the snackbar answered.
            assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
        }

    @Test
    fun `no prompt when the user turned it off`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        ratingPrompts.enabled = false
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onToggleEpisodeWatch(episodeTwo())

        assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
    }

    @Test
    fun `no prompt for an episode that already has a rating`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 2, isWatched = false, userRating = 7.0),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onToggleEpisodeWatch(episodeTwo())

        assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
    }

    @Test
    fun `the episode menu opens the sheet even when the prompt is off`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            ratingPrompts.enabled = false
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onEditEpisodeRating(episodeTwo())

            assertThat(viewModel.uiState.value.ratingSheetEpisode).isEqualTo(episodeTwo())
        }

    @Test
    fun `saving the sheet writes rating, like and review and closes the prompt`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
            viewModel.onToggleEpisodeWatch(episodeTwo())

            viewModel.onSaveEpisodeFeedback(episodeTwo(), 8.5, isLiked = true, review = "قوية")

            assertThat(repository.episodeFeedbackCalls).containsExactly(
                EpisodeFeedback(1, 2, 8.5, true, "قوية"),
            )
            assertThat(viewModel.uiState.value.ratingSheetEpisode).isNull()
        }

    @Test
    fun `watched until here marks every earlier episode once`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        val target = EpisodeItem(
            episodeId = 102,
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Episode 2",
            overview = null,
            stillPath = null,
            airDate = null,
            runtime = null,
        )
        viewModel.onWatchUntil(target)

        assertThat(repository.episodeWatchedCalls)
            .containsExactly(Triple(1, 1, true), Triple(1, 2, true))
            .inOrder()
        assertThat(repository.episodeSeasonTotals).containsExactly(2, 2)
        assertThat(repository.rememberedTitles).containsExactly(MEDIA_ID)
    }

    @Test
    fun `watched until here skips episodes already watched`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 1, isWatched = true, userRating = null),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        val target = EpisodeItem(
            episodeId = 102,
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Episode 2",
            overview = null,
            stillPath = null,
            airDate = null,
            runtime = null,
        )
        viewModel.onWatchUntil(target)

        assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
    }

    @Test
    fun `completing a series marks every episode and the title with the chosen date`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onCompleteSeries(COMPLETION_DATE)

            assertThat(repository.episodeWatchedCalls)
                .hasSize(SEASON_EPISODE_COUNT * SERIES_SEASON_COUNT)
            assertThat(repository.episodeWatchedCalls.all { it.third }).isTrue()
            assertThat(repository.episodeWatchedAtCalls).containsExactly(
                COMPLETION_DATE,
                COMPLETION_DATE,
                COMPLETION_DATE,
                COMPLETION_DATE,
            )
            assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
            assertThat(repository.watchedAtCalls).containsExactly(COMPLETION_DATE)
        }

    @Test
    fun `marking a season writes the chosen date only to unwatched episodes`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(
                EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onMarkSeasonWatched(1, COMPLETION_DATE)

            assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
            assertThat(repository.episodeWatchedAtCalls).containsExactly(COMPLETION_DATE)
        }

    @Test
    fun `marking the final episode completes the series automatically`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails().copy(
            numberOfEpisodes = 4,
            seasons = listOf(
                seasonSummary(number = 1, episodes = 2),
                seasonSummary(number = 2, episodes = 2),
            ),
        )
        repository.episodeStates.value = listOf(
            EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            EpisodeWatchState(1, 2, isWatched = true, userRating = null),
            EpisodeWatchState(2, 1, isWatched = true, userRating = null),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        val last = EpisodeItem(
            episodeId = 202,
            seasonNumber = 2,
            episodeNumber = 2,
            name = "Finale",
            overview = null,
            stillPath = null,
            airDate = null,
            runtime = null,
        )

        viewModel.onToggleEpisodeWatch(last)

        assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
    }

    @Test
    fun `a stale watched flag in the UI never skips completion after a late mark`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                numberOfEpisodes = SEASON_EPISODE_COUNT,
                seasons = listOf(seasonSummary(number = 1, episodes = SEASON_EPISODE_COUNT)),
            )
            repository.episodeStates.value = listOf(watchedState(1, 1))
            repository.seedUserState(
                UserMediaState(
                    mediaId = MEDIA_ID,
                    mediaType = MEDIA_TYPE_TV,
                    userRating = null,
                    review = null,
                    isLiked = false,
                    isInWatchlist = false,
                    isWatched = true,
                    watchedAt = COMPLETION_DATE,
                ),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onToggleEpisodeWatch(episodeTwo())

            // The screen's copy of the title says watched; the repository still gets the check.
            assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
        }

    @Test
    fun `marking one season never completes a series with another season left`() =
        runTest(testDispatcher) {
            // The stored history already holds one episode; this season adds two more, so the
            // series sits at three of four. Counting the batch twice would complete it.
            repository.refreshResult = seriesDetails().copy(
                numberOfEpisodes = SEASON_EPISODE_COUNT * 2,
                seasons = listOf(
                    seasonSummary(number = 1, episodes = SEASON_EPISODE_COUNT),
                    seasonSummary(number = 2, episodes = SEASON_EPISODE_COUNT),
                ),
            )
            repository.episodeStates.value = listOf(
                EpisodeWatchState(2, 1, isWatched = true, userRating = null),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onMarkSeasonWatched(1, COMPLETION_DATE)

            assertThat(repository.episodeWatchedCalls).hasSize(SEASON_EPISODE_COUNT)
            assertThat(repository.watchedCalls).isEmpty()
        }

    @Test
    fun `a season's marking records an announced episode too`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.futureEpisodes = setOf(1 to 2)
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onMarkSeasonWatched(1, COMPLETION_DATE)

        // An air date is a display fact: the announced half of the season is written like the
        // rest, and the row is the place that says it has not aired yet.
        assertThat(repository.episodeWatchedCalls)
            .containsExactly(Triple(1, 1, true), Triple(1, 2, true))
            .inOrder()
    }

    @Test
    fun `the row records an announced episode`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onToggleEpisodeWatch(announcedEpisode())

        assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
    }

    @Test
    fun `the next-up card offers an announced episode and its tap records it`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.futureEpisodes = setOf(1 to 2)
            repository.episodeStates.value = listOf(
                EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            // The card names the hole whatever its air date.
            assertThat(viewModel.uiState.value.nextUp?.episodeNumber).isEqualTo(2)

            viewModel.onMarkNextEpisode()

            // The write happens, and the post-watch question follows it like it does for a row.
            assertThat(repository.episodeWatchedCalls).containsExactly(Triple(1, 2, true))
            assertThat(viewModel.uiState.value.ratingSheetEpisode?.episodeNumber).isEqualTo(2)
        }

    @Test
    fun `a season with an unwatched announced episode is not complete`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.futureEpisodes = setOf(1 to 2)
            repository.episodeStates.value = listOf(
                EpisodeWatchState(1, 1, isWatched = true, userRating = null),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            val progress = viewModel.uiState.value.selectedSeasonProgress

            // One hole left, so the season is not finished; the announced episode is not debt.
            assertThat(progress?.watched).isEqualTo(1)
            assertThat(progress?.total).isEqualTo(2)
            assertThat(progress?.fraction).isLessThan(1f)
            assertThat(progress?.minutesLeft).isEqualTo(0)
        }

    @Test
    fun `a series selects and loads its first season`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(1)
        assertThat(repository.seasonRequests).containsExactly(1)
        assertThat(viewModel.uiState.value.seasons).containsKey(1)
    }

    @Test
    fun `selecting a season loads it once and caches it`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onSelectSeason(2)
        viewModel.onSelectSeason(1)
        viewModel.onSelectSeason(2)

        assertThat(repository.seasonRequests).containsExactly(1, 2).inOrder()
        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(2)
    }

    @Test
    fun `the ratings matrix fills in every season in the background`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails().copy(
            externalIds = ExternalIds(imdbId = "tt0903747"),
        )
        ratings.episodeRatingsBySeason = mapOf(
            1 to mapOf(1 to RatingValue(value = 8.6, source = RatingSource.IMDB)),
            2 to mapOf(1 to RatingValue(value = 9.2, source = RatingSource.IMDB)),
        )

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(ratings.requestedSeasons).containsAtLeast(1, 2)
        assertThat(viewModel.uiState.value.episodeRatings).containsKey(1)
        assertThat(viewModel.uiState.value.episodeRatings).containsKey(2)
    }

    @Test
    fun `a season the cache already holds paints without waiting for the network`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            ratings.cachedBySeason = mapOf(
                2 to mapOf(1 to RatingValue(value = 8.4, source = RatingSource.IMDB)),
            )
            // The network has nothing to add: what is shown comes from the stored season alone.
            ratings.episodeRatingsBySeason = emptyMap()
            ratings.failSeasons = setOf(2)

            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.episodeRatings[2]?.get(1)?.value).isEqualTo(8.4)
        }

    @Test
    fun `a season already painted from stored rows is not published again when the network agrees`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            val seasonOne = mapOf(1 to RatingValue(value = 8.6, source = RatingSource.IMDB))
            ratings.cachedBySeason = mapOf(1 to seasonOne)
            ratings.episodeRatingsBySeason = mapOf(
                1 to seasonOne,
                2 to mapOf(1 to RatingValue(value = 9.2, source = RatingSource.IMDB)),
            )

            val viewModel = viewModel()
            val emissions = mutableListOf<Map<Int, Map<Int, RatingValue>>>()
            val collector = launch(testDispatcher) {
                viewModel.uiState.collect { emissions += it.episodeRatings }
            }
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
            advanceUntilIdle()
            collector.cancel()

            // Stored rows painted it, then the identical network answer must not publish it again:
            // each season holds exactly one published value (plus «not yet published» = null).
            assertThat(emissions.map { it[1] }.distinct()).hasSize(2)
            assertThat(emissions.map { it[2] }.distinct()).hasSize(2)
        }

    @Test
    fun `the selected season is asked for once, not twice`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails().copy(
            externalIds = ExternalIds(imdbId = "tt0903747"),
        )

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(ratings.requestedSeasons).containsExactly(1, 2)
    }

    @Test
    fun `every season is asked for once per visit and moving between them does not ask again`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )

            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
            advanceUntilIdle()
            // The ratings tab and the season tabs both read the same grid: returning to a season
            // must not send its request a second time.
            viewModel.onSelectSeason(2)
            viewModel.onSelectSeason(1)
            viewModel.onSelectSeason(2)
            advanceUntilIdle()

            assertThat(ratings.requestedSeasons).containsExactly(1, 2)
        }

    @Test
    fun `every ratings request carries the stored episode count of its season`() = runTest(testDispatcher) {
        // The production guard for «zero network»: the repository can only skip the check when the
        // screen actually tells it how many episodes the season has.
        repository.refreshResult = seriesDetails().copy(
            externalIds = ExternalIds(imdbId = "tt0903747"),
        )

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(ratings.requestedSeasons.zip(ratings.expectedCounts))
            .containsExactly(1 to 3, 2 to 2)
        assertThat(ratings.expectedCounts).doesNotContain(null)
    }

    @Test
    fun `the selected season is asked for first, not by season number`() = runTest(testDispatcher) {
        // Selecting season 2 while the list is ordered [2, 1]: the matrix used to launch in
        // ascending order, so the visible season could arrive last.
        repository.refreshResult = seriesDetails().copy(
            externalIds = ExternalIds(imdbId = "tt0903747"),
            seasons = listOf(seasonSummary(2, 2), seasonSummary(1, 3)),
        )
        // The selected season's episode list never arrives, so its ratings request is the only
        // evidence of order.
        repository.hangSeasonLoads = setOf(2)

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(2)
        assertThat(ratings.requestedSeasons.first()).isEqualTo(2)
        assertThat(ratings.requestedSeasons).containsExactly(2, 1)
    }

    @Test
    fun `one unresponsive season does not hold the other seasons`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails().copy(
            externalIds = ExternalIds(imdbId = "tt0903747"),
        )
        ratings.episodeRatingsBySeason = mapOf(
            2 to mapOf(1 to RatingValue(value = 9.2, source = RatingSource.IMDB)),
        )
        ratings.hangSeasons = setOf(1)

        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        // The hung season ends as a timeout; the other season must already be on screen.
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.episodeRatings[2]?.get(1)?.value).isEqualTo(9.2)
    }

    @Test
    fun `a ratings request that exceeds the timeout is announced as a retryable failure`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            // Season 1's answer never arrives: only the timeout can end its request.
            ratings.hangSeasons = setOf(1)
            ratings.episodeRatingsBySeason = mapOf(
                1 to mapOf(1 to RatingValue(value = 8.6, source = RatingSource.IMDB)),
                2 to mapOf(1 to RatingValue(value = 9.2, source = RatingSource.IMDB)),
            )
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
            advanceUntilIdle()

            // A timeout surfaces as the season's failure, not as a cancelled load: the
            // other season painted and season 1 can be asked for again.
            assertThat(viewModel.uiState.value.episodeRatingsFailedSeasons).containsExactly(1)
            assertThat(viewModel.uiState.value.episodeRatings[2]?.get(1)?.value).isEqualTo(9.2)

            ratings.hangSeasons = emptySet()
            viewModel.onRetryEpisodeRatings()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.episodeRatingsFailedSeasons).isEmpty()
            assertThat(viewModel.uiState.value.episodeRatings[1]?.get(1)?.value).isEqualTo(8.6)
        }

    @Test
    fun `a failed episode-ratings request is announced instead of staying silent`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            ratings.errorSeasons = setOf(1)

            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.episodeRatingsFailedSeasons).containsExactly(1)
            assertThat(viewModel.uiState.value.episodeRatings).doesNotContainKey(1)
        }

    @Test
    fun `retrying episode ratings asks for the failed season again and clears the failure`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            ratings.errorSeasons = setOf(1)
            ratings.episodeRatingsBySeason = mapOf(
                1 to mapOf(1 to RatingValue(value = 8.6, source = RatingSource.IMDB)),
            )

            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
            // The second attempt finds the network healthy again.
            ratings.errorSeasons = emptySet()

            viewModel.onRetryEpisodeRatings()

            // Twice, not once: the first failure must not have left the season behind the guard.
            assertThat(ratings.requestedSeasons.filter { it == 1 }).hasSize(2)
            assertThat(viewModel.uiState.value.episodeRatingsFailedSeasons).isEmpty()
            assertThat(viewModel.uiState.value.episodeRatings[1]?.get(1)?.value).isEqualTo(8.6)
        }

    @Test
    fun `a failed season does not erase the ratings of a season that succeeded`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails().copy(
                externalIds = ExternalIds(imdbId = "tt0903747"),
            )
            ratings.errorSeasons = setOf(1)
            ratings.episodeRatingsBySeason = mapOf(
                2 to mapOf(1 to RatingValue(value = 9.2, source = RatingSource.IMDB)),
            )

            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.episodeRatingsFailedSeasons).containsExactly(1)
            assertThat(viewModel.uiState.value.episodeRatings[2]?.get(1)?.value).isEqualTo(9.2)
        }

    @Test
    fun `episode progress is exposed for the header stats`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 1, isWatched = true, userRating = null),
            EpisodeWatchState(seasonNumber = 1, episodeNumber = 2, isWatched = true, userRating = 5.0),
        )
        val viewModel = viewModel()

        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        viewModel.uiState.test {
            assertThat(expectMostRecentItem().watchedEpisodes).isEqualTo(2)
        }
    }

    private fun movieDetails() = MediaDetails(
        mediaId = MEDIA_ID,
        mediaType = MEDIA_TYPE,
        title = "The Shawshank Redemption",
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = null,
        backdropPath = null,
        releaseDate = "1994-09-23",
        runtime = 142,
        status = "Released",
        homepage = null,
        genres = emptyList(),
        externalIds = null,
        imdbRating = null,
        numberOfSeasons = null,
        numberOfEpisodes = null,
        seasons = emptyList(),
        cast = emptyList(),
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        fetchedAt = 1L,
    )

    private fun seriesDetails() = movieDetails().copy(
        mediaType = MEDIA_TYPE_TV,
        title = "Breaking Bad",
        runtime = 45,
        numberOfSeasons = 2,
        numberOfEpisodes = 5,
        seasons = listOf(
            seasonSummary(number = 1, episodes = 3),
            seasonSummary(number = 2, episodes = 2),
        ),
    )

    private fun seasonSummary(number: Int, episodes: Int) = SeasonSummary(
        seasonNumber = number,
        name = "Season $number",
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodes,
        numbers = (1..episodes).toList(),
    )

    @Test
    fun `clearing the custom poster restores the default and deletes the file`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        customPosters.state.value = mapOf(
            customPosterKey(MEDIA_TYPE, MEDIA_ID) to "file:///old.jpg",
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onClearCustomPoster()

        assertThat(customPosters.state.value).doesNotContainKey(customPosterKey(MEDIA_TYPE, MEDIA_ID))
        assertThat(posterFiles.deleted).contains("file:///old.jpg")
    }

    @Test
    fun `selecting a TMDB poster stores it and deletes the previous file`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        customPosters.state.value = mapOf(
            customPosterKey(MEDIA_TYPE, MEDIA_ID) to "file:///old.jpg",
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.onCustomPosterSelected(TMDB_POSTER_URL)

        assertThat(customPosters.state.value[customPosterKey(MEDIA_TYPE, MEDIA_ID)])
            .isEqualTo(TMDB_POSTER_URL)
        assertThat(posterFiles.deleted).contains("file:///old.jpg")
    }

    @Test
    fun `loading poster choices publishes the TMDB posters`() = runTest(testDispatcher) {
        repository.refreshResult = movieDetails()
        imageChoices.postersResult = listOf(ImageChoice(TMDB_POSTER_URL, "thumb"))
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE, MEDIA_ID)

        viewModel.loadPosterChoices()

        assertThat(viewModel.uiState.value.posterChoices).containsExactly(
            ImageChoice(TMDB_POSTER_URL, "thumb"),
        )
        assertThat(viewModel.uiState.value.posterChoicesLoading).isFalse()
        assertThat(viewModel.uiState.value.posterChoicesFailed).isFalse()
    }

    @Test
    fun `spoiler protection follows the global preference on a started series`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(watchedState(1, 1))
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.spoilerProtection).isTrue()
            assertThat(viewModel.uiState.value.spoilerOverride).isNull()
        }

    @Test
    fun `while the next episode is unaired protection narrows to stills and overviews`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            // The next unwatched episode (S1E2) is dated in the future: not aired yet.
            repository.futureEpisodes = setOf(1 to 2)
            repository.episodeStates.value = listOf(watchedState(1, 1))
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            // The full scope stands down until that episode airs; the visual scope remains.
            assertThat(viewModel.uiState.value.spoilerProtection).isFalse()
            assertThat(viewModel.uiState.value.spoilerVisualProtection).isTrue()
        }

    @Test
    fun `once the next episode has aired the full protection scope applies`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(watchedState(1, 1))
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.spoilerProtection).isTrue()
            assertThat(viewModel.uiState.value.spoilerVisualProtection).isTrue()
        }

    @Test
    fun `an unstarted series is never protected, whatever the preference`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            spoilerProtection.values.value = mapOf(MEDIA_ID to true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.watchedEpisodes).isEqualTo(0)
            assertThat(viewModel.uiState.value.spoilerProtection).isFalse()
        }

    @Test
    fun `unwatched specials do not keep protection on a finished regular run`() =
        runTest(testDispatcher) {
            // Specials (season 0) exist and are unwatched; the sealed total is the regular
            // seasons only (2 + 2 here, matching the fake's loaded spines), so finishing the
            // regular run finishes the series for protection too.
            repository.refreshResult = seriesDetails().copy(
                numberOfEpisodes = 4,
                seasons = listOf(
                    seasonSummary(number = 0, episodes = 2),
                    seasonSummary(number = 1, episodes = 2),
                    seasonSummary(number = 2, episodes = 2),
                ),
            )
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            // One regular episode left: protection is on, specials or not.
            repository.episodeStates.value = listOf(
                watchedState(1, 1),
                watchedState(1, 2),
                watchedState(2, 1),
            )
            assertThat(viewModel.uiState.value.spoilerProtection).isTrue()
            assertThat(viewModel.uiState.value.spoilerVisualProtection).isTrue()

            // The regular run completes while the specials stay unwatched: both scopes off.
            repository.episodeStates.value = listOf(
                watchedState(1, 1),
                watchedState(1, 2),
                watchedState(2, 1),
                watchedState(2, 2),
            )
            assertThat(viewModel.uiState.value.watchedEpisodes).isEqualTo(4)
            assertThat(viewModel.uiState.value.nextUp).isNull()
            assertThat(viewModel.uiState.value.spoilerProtection).isFalse()
            assertThat(viewModel.uiState.value.spoilerVisualProtection).isFalse()
        }

    @Test
    fun `a per-series choice outranks the global preference both ways`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(watchedState(1, 1))
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            spoilerProtection.values.value = mapOf(MEDIA_ID to false)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.spoilerProtection).isFalse()
            assertThat(viewModel.uiState.value.spoilerOverride).isFalse()

            // Clearing the choice hands the series back to the global preference.
            viewModel.onClearSpoilerOverride()
            assertThat(viewModel.uiState.value.spoilerProtection).isTrue()
            assertThat(viewModel.uiState.value.spoilerOverride).isNull()
        }

    @Test
    fun `the opening season is the next-up season while protection is effective`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            // Season 1 finished, so the hole the user must reach is in season 2.
            repository.episodeStates.value = listOf(
                watchedState(1, 1),
                watchedState(1, 2),
                watchedState(1, 3),
            )
            appPreferences.values.value = AppPreferences(spoilerProtection = true)
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            assertThat(viewModel.uiState.value.nextUp?.seasonNumber).isEqualTo(2)
            assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(2)
        }

    @Test
    fun `the opening season stays the first while protection is off`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(
            watchedState(1, 1),
            watchedState(1, 2),
            watchedState(1, 3),
        )
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        assertThat(viewModel.uiState.value.selectedSeason).isEqualTo(1)
    }

    @Test
    fun `marking the next episode advances the next-up card`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.episodeStates.value = listOf(watchedState(1, 1))
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)
        assertThat(viewModel.uiState.value.nextUp?.episodeNumber).isEqualTo(2)

        viewModel.onMarkNextEpisode()

        assertThat(repository.episodeWatchedCalls).contains(Triple(1, 2, true))
        assertThat(viewModel.uiState.value.nextUp?.episodeNumber).isEqualTo(3)
    }

    @Test
    fun `finishing at the title level writes the flag and its date only`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

        viewModel.onFinishSeriesTitle(COMPLETION_DATE)

        assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to true)
        assertThat(repository.watchedAtCalls).containsExactly(COMPLETION_DATE)
        // No episode row was fabricated for the finish.
        assertThat(repository.episodeWatchedCalls).isEmpty()
    }

    @Test
    fun `undoing a title-level finish clears only the flag, episodes untouched`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            repository.episodeStates.value = listOf(watchedState(1, 1), watchedState(1, 2))
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, MEDIA_ID)

            viewModel.onUncompleteSeriesTitleOnly()

            assertThat(repository.watchedCalls).containsExactly(MEDIA_ID to false)
            assertThat(repository.episodeWatchedCalls).isEmpty()
            assertThat(viewModel.uiState.value.episodeStates[1]?.values?.count { it.isWatched })
                .isEqualTo(2)
        }

    private companion object {
        const val MEDIA_ID = 1396L
        const val MEDIA_TYPE = "movie"
        const val MEDIA_TYPE_TV = "tv"
        const val TMDB_POSTER_URL = "https://image.tmdb.org/t/p/w500/poster.jpg"
    }
}

private const val SEASON_EPISODE_COUNT = 2
private const val SERIES_SEASON_COUNT = 2
private const val COMPLETION_DATE = 1_700_000_000_000L
private const val OLD_WATCH_DATE = 1_600_000_000_000L
private const val FUTURE_AIR_DATE = "2030-01-01"

private fun watchedState(season: Int, episode: Int) = EpisodeWatchState(
    seasonNumber = season,
    episodeNumber = episode,
    isWatched = true,
    userRating = null,
)

private fun episodeTwo() = EpisodeItem(
    episodeId = 102,
    seasonNumber = 1,
    episodeNumber = 2,
    name = "Episode 2",
    overview = null,
    stillPath = null,
    airDate = null,
    runtime = null,
)

/** The same row with the air date TMDB announces it with: tomorrow, still in the future. */
private fun announcedEpisode() = episodeTwo().copy(airDate = FUTURE_AIR_DATE)

private class FakeDetailsRepository : DetailsRepository {

    private val detailsFlow = MutableStateFlow<MediaDetails?>(null)
    private val userFlow = MutableStateFlow<UserMediaState?>(null)
    val episodeStates = MutableStateFlow<List<EpisodeWatchState>>(emptyList())

    var refreshResult: MediaDetails? = null

    /** Episodes TMDB has announced but not aired — the calendar of the fake. */
    var futureEpisodes: Set<Pair<Int, Int>> = emptySet()

    /** Makes every episode write fail, the way a broken database would. */
    var failWrites = false

    /** Makes every watchlist write fail, the way a broken database would. */
    var failWatchlist = false

    /** Makes the series-completion follow-up fail, the way a broken database would. */
    var failCompleteIfAllWatched = false

    val watchlistCalls = mutableListOf<Pair<Long, Boolean>>()
    val watchedCalls = mutableListOf<Pair<Long, Boolean>>()
    val watchedAtCalls = mutableListOf<Long?>()
    val episodeWatchedAtCalls = mutableListOf<Long?>()
    val ratingCalls = mutableListOf<Double?>()
    val likedCalls = mutableListOf<Pair<Long, Boolean>>()
    val reviewCalls = mutableListOf<String?>()
    val episodeWatchedCalls = mutableListOf<Triple<Int, Int, Boolean>>()
    val rememberedTitles = mutableListOf<Long>()
    val episodeSeasonTotals = mutableListOf<Int?>()
    val seasonRequests = mutableListOf<Int>()

    /** Seasons whose load never returns, to prove which ratings request went out first. */
    var hangSeasonLoads: Set<Int> = emptySet()

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> =
        detailsFlow

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? {
        refreshResult?.let { detailsFlow.value = it }
        return refreshResult
    }

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        force: Boolean,
    ): SeasonDetails {
        seasonRequests += seasonNumber
        if (seasonNumber in hangSeasonLoads) awaitCancellation()
        return SeasonDetails(
            seasonNumber = seasonNumber,
            name = null,
            overview = null,
            posterPath = null,
            episodes = (1..SEASON_EPISODE_COUNT).map { number ->
                EpisodeItem(
                    episodeId = seasonNumber * 100L + number,
                    seasonNumber = seasonNumber,
                    episodeNumber = number,
                    name = "Episode $number",
                    overview = null,
                    stillPath = null,
                    airDate = if ((seasonNumber to number) in futureEpisodes) {
                        FUTURE_AIR_DATE
                    } else {
                        null
                    },
                    runtime = null,
                )
            },
            numbers = (1..SEASON_EPISODE_COUNT).toList(),
        )
    }

    /** Mirrors Room: a write re-emits the row, so a test can see state that moved under the VM. */
    fun seedUserState(state: UserMediaState?) {
        userFlow.value = state
    }

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = userFlow

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) {
        if (failWatchlist) error("watchlist write failed")
        watchlistCalls += media.mediaId to inWatchlist
        userFlow.value = UserMediaState(
            mediaId = media.mediaId,
            mediaType = media.mediaType,
            userRating = userFlow.value?.userRating,
            review = userFlow.value?.review,
            isLiked = userFlow.value?.isLiked == true,
            isInWatchlist = inWatchlist,
        )
    }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) {
        likedCalls += media.mediaId to liked
        userFlow.value = userFlow.value?.copy(isLiked = liked)
    }

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) {
        watchedCalls += media.mediaId to watched
        watchedAtCalls += watchedAt
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) {
        ratingCalls += rating
        userFlow.value = userFlow.value?.copy(userRating = rating)
    }

    override suspend fun setReview(media: MediaSummary, review: String?) {
        reviewCalls += review
        userFlow.value = userFlow.value?.copy(review = review)
    }

    override suspend fun rememberTitle(media: MediaSummary) {
        rememberedTitles += media.mediaId
    }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = episodeStates

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) {
        // The single-episode path fails like the batch path does when the database is broken.
        if (failWrites) error("write failed")
        episodeWatchedCalls += Triple(seasonNumber, episodeNumber, watched)
        episodeSeasonTotals += seasonTotal
        episodeWatchedAtCalls += watchedAt
        episodeStillCalls += stillPath
    }

    val episodeStillCalls = mutableListOf<String?>()

    /** Mirrors a transaction: every mark lands exactly as one single-episode write would. */
    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) {
        if (failWrites) error("write failed")
        seed()
        episodes.forEach { mark ->
            setEpisodeWatched(
                showId = showId,
                mediaType = mediaType,
                seasonNumber = mark.season,
                episodeNumber = mark.number,
                episodeId = mark.episodeId,
                title = mark.title,
                watched = watched,
                seasonTotal = mark.seasonTotal,
                watchedAt = watchedAt,
                stillPath = mark.stillPath,
            )
            watchedEpisodes[mark.season to mark.number] = watched
        }
        // Room would re-emit the show's states right after the write; mirror that so a test can
        // see a screen whose state is already ahead of its own bookkeeping.
        episodeStates.value = watchedEpisodes.map { (position, isWatched) ->
            EpisodeWatchState(
                seasonNumber = position.first,
                episodeNumber = position.second,
                isWatched = isWatched,
                userRating = null,
            )
        }
    }

    /** The stored history, seeded once from [episodeStates] the way Room would answer. */
    private val watchedEpisodes = mutableMapOf<Pair<Int, Int>, Boolean>()
    private var seeded = false

    override suspend fun completeIfAllEpisodesWatched(media: MediaSummary, totalEpisodes: Int?) {
        if (failCompleteIfAllWatched) throw IOException("completion check failed")
        val total = totalEpisodes?.takeIf { it > 0 } ?: return
        if (watchedEpisodeCount(media.mediaId) >= total) {
            setWatched(media, watched = true)
        }
    }

    override suspend fun watchedEpisodeCount(showId: Long): Int {
        seed()
        return watchedEpisodes.values.count { it }
    }

    private fun seed() {
        if (seeded) return
        seeded = true
        episodeStates.value.forEach {
            watchedEpisodes[it.seasonNumber to it.episodeNumber] = it.isWatched
        }
    }

    val episodeFeedbackCalls = mutableListOf<EpisodeFeedback>()

    /** Makes the feedback write fail, the way a broken database would. */
    var failFeedback = false

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        if (failFeedback) error("feedback write failed")
        episodeFeedbackCalls += EpisodeFeedback(seasonNumber, episodeNumber, rating, isLiked, review)
    }

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = flowOf(false)

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = Unit

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = null
}

private class FakeCustomPosterRepository : CustomPosterRepository {

    val state = MutableStateFlow<Map<String, String>>(emptyMap())
    val cleared = mutableListOf<String>()

    override val overrides: Flow<Map<String, String>> = state

    override suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String? {
        val key = customPosterKey(mediaType, mediaId)
        val previous = state.value[key]
        state.value = state.value + (key to url)
        return previous
    }

    override suspend fun clearPoster(mediaType: String, mediaId: Long): String? {
        val key = customPosterKey(mediaType, mediaId)
        val previous = state.value[key]
        state.value = state.value - key
        cleared += key
        return previous
    }

    override suspend fun cloudSources(): Map<String, String> = state.value
}

private class FakePosterFileStore : PosterFileStore {

    var nextStored: String? = "file:///custom.jpg"
    val deleted = mutableListOf<String?>()

    override suspend fun store(mediaType: String, mediaId: Long, uri: android.net.Uri): String? =
        nextStored

    override fun delete(url: String?) {
        deleted += url
    }
}

private class FakeImageChoicesRepository : ImageChoicesRepository {

    var postersResult: List<ImageChoice> = emptyList()
    var backdropsResult: List<ImageChoice> = emptyList()

    override suspend fun choices(item: ListItem): List<ImageChoice> = emptyList()

    override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> =
        postersResult

    override suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice> =
        backdropsResult
}

private class FakeEpisodeRatingPromptSettings : EpisodeRatingPromptSettings {

    var enabled = true

    /** Makes the settings read itself fail, the way a broken preference store would. */
    var failReads = false

    override suspend fun isPromptEnabled(): Boolean {
        if (failReads) throw IOException("prompt setting unreadable")
        return enabled
    }

    override suspend fun setPromptEnabled(enabled: Boolean) {
        this.enabled = enabled
    }
}

/** The per-series spoiler choices, written by the actions sheet path and observed by the VM. */
private class FakeSpoilerProtection : SpoilerProtectionSource, SpoilerProtectionSettings {

    val values = MutableStateFlow<Map<Long, Boolean>>(emptyMap())

    override val overrides: Flow<Map<Long, Boolean>> = values

    override suspend fun setOverride(mediaId: Long, protect: Boolean) {
        values.value = values.value + (mediaId to protect)
    }

    override suspend fun clearOverride(mediaId: Long) {
        values.value = values.value - mediaId
    }
}

private data class EpisodeFeedback(
    val season: Int,
    val episode: Int,
    val rating: Double?,
    val isLiked: Boolean,
    val review: String?,
)
