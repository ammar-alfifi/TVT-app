package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListField
import com.alfifi.tvtracker.core.domain.model.SmartListNamePart
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The editor never shows a count that belongs to a different definition. */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass")
class SmartListEditorViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val smartLists = FakeSmartListRepository()

    private val browse = FakeGenreSource()

    private fun viewModel() = SmartListEditorViewModel(library, smartLists, browse) { definition, source ->
        definition.nameParts().joinToString(" · ") { part ->
            if (part is SmartListNamePart.Genres) {
                part.genreIds.joinToString(" أو ") { id -> source.genreLabels[id] ?: "نوع" }
            } else {
                part.javaClass.simpleName
            }
        }
    }

    @Test
    fun `the count follows a changed rule and the query sees it`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)

        smartLists.preview.value = SmartListPreview(2, null)
        viewModel.onScopeSelect(SmartListScope.SERIES)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.matchCount).isEqualTo(2)
        assertThat(smartLists.previews.last().first.scope).isEqualTo(SmartListScope.SERIES)
    }

    @Test
    fun `an episode list drops the rules it cannot honour`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "8")
        viewModel.onWatchlistSelect(true)
        advanceUntilIdle()

        viewModel.onScopeSelect(SmartListScope.EPISODES)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // Episodes carry their own IMDb score, so that rule stays; the watchlist rule leaves.
        assertThat(state.minImdb).isEqualTo("8")
        assertThat(state.inWatchlist).isNull()
        assertThat(state.definition.conditions.inWatchlist).isNull()
        assertThat(state.definition.conditions.minImdbRating).isEqualTo(8.0)
        assertThat(state.definition.scope).isEqualTo(SmartListScope.EPISODES)
        assertThat(state.definition.isValid).isTrue()
        assertThat(smartLists.previews.last().first.scope).isEqualTo(SmartListScope.EPISODES)
    }

    @Test
    fun `a year typed in arabic-indic digits is read, not rejected`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)

        viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "٢٠٠٠")
        viewModel.onNumberChange(SmartRuleField.YEAR_TO, "٢٠٢٠")
        viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "٨٫٥")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.yearFrom).isEqualTo("2000")
        assertThat(state.yearTo).isEqualTo("2020")
        assertThat(state.minImdb).isEqualTo("8.5")
        assertThat(state.fieldErrors).isEmpty()
        assertThat(state.fieldErrors).isEmpty()
        assertThat(state.canSave).isTrue()
        assertThat(state.definition.conditions.yearFrom).isEqualTo(2000)
        assertThat(state.definition.conditions.minImdbRating).isEqualTo(8.5)
    }

    @Test
    fun `an invalid range blocks the save and clears the old count`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)

        viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "2020")
        viewModel.onNumberChange(SmartRuleField.YEAR_TO, "2000")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.canSave).isFalse()
        assertThat(state.fieldErrors).containsKey(SmartListField.YEAR_FROM)
        assertThat(state.matchCount).isNull()
        assertThat(state.definition.isValid).isFalse()
    }

    @Test
    fun `a name change alone does not run the match query again`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()
        val requests = smartLists.previews.size

        viewModel.onNameChange("اسم اختبار")
        advanceUntilIdle()

        assertThat(smartLists.previews).hasSize(requests)
        assertThat(viewModel.uiState.value.matchCount).isEqualTo(7)
    }

    @Test
    fun `a failed read offers a retry and cannot overwrite the definition it never saw`() =
        runTest(testDispatcher) {
            smartLists.failKind = true
            val viewModel = viewModel()

            viewModel.load(5L)
            advanceUntilIdle()

            val failed = viewModel.uiState.value
            assertThat(failed.loaded).isTrue()
            assertThat(failed.loadError).isTrue()
            assertThat(failed.canSave).isFalse()

            // A blocked form must not write: the definition on screen belongs to no list.
            viewModel.onSave()
            advanceUntilIdle()
            assertThat(smartLists.updated).isEmpty()
            assertThat(smartLists.created).isEmpty()

            // The retry is the way out, and it reloads the real definition.
            smartLists.failKind = false
            viewModel.retry()
            advanceUntilIdle()

            val recovered = viewModel.uiState.value
            assertThat(recovered.loadError).isFalse()
            assertThat(recovered.loaded).isTrue()
        }

    @Test
    fun `a definition that needs repair opens the rule editor prefilled and warns`() =
        runTest(testDispatcher) {
            smartLists.kinds.value = mapOf(
                5L to com.alfifi.tvtracker.core.domain.model.CustomListKind.NeedsRepair(
                    com.alfifi.tvtracker.core.domain.model.SmartListRepair(
                        sourcePayload = "{}",
                        reason = "unsupported version",
                    ),
                ),
            )
            val viewModel = viewModel()

            viewModel.load(5L)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.needsRepair).isTrue()
            assertThat(state.loaded).isTrue()
            assertThat(state.loadError).isFalse()
        }

    @Test
    fun `several genres toggle on and off and reach the saved definition`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.MOVIES)
        advanceUntilIdle()

        viewModel.onGenreSelect(28)
        viewModel.onGenreSelect(35)
        advanceUntilIdle()
        // «أكشن أو خيال علمي»: two chips, one rule, and the suggestion names both.
        assertThat(viewModel.uiState.value.definition.conditions.genreIds)
            .containsExactly(28, 35)
        assertThat(viewModel.uiState.value.name).contains("أكشن أو كوميديا")

        // A second tap on a chosen chip removes only that one.
        viewModel.onGenreSelect(28)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.definition.conditions.genreIds).containsExactly(35)

        viewModel.onSave()
        advanceUntilIdle()
        assertThat(smartLists.created.single().third.conditions.genreIds).containsExactly(35)
    }

    @Test
    fun `the library rule and a manual list rule reach the saved definition`() = runTest(testDispatcher) {
        library.lists.value = listOf(
            CustomList(
                id = 4,
                name = "قائمتي",
                description = null,
                coverUrl = null,
                itemCount = 2,
                createdAt = 1,
                sortOrder = 0,
            ),
        )
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()

        // «من قائمة» offers manual lists only; a smart list stores no rows to belong to.
        assertThat(viewModel.uiState.value.lists.map { it.name }).contains("قائمتي")

        viewModel.onLibraryMembershipSelect(true)
        viewModel.onMemberListSelect(4)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.definition.conditions.inLibrary).isTrue()
        assertThat(viewModel.uiState.value.definition.conditions.memberOfListId).isEqualTo(4)

        viewModel.onSave()
        advanceUntilIdle()
        val saved = smartLists.created.single().third.conditions
        assertThat(saved.inLibrary).isTrue()
        assertThat(saved.memberOfListId).isEqualTo(4)
    }

    @Test
    fun `a list deleted after the rule was saved is marked, never dropped`() = runTest(testDispatcher) {
        smartLists.kinds.value = mapOf(
            9L to CustomListKind.Smart(
                SmartListDefinition(
                    conditions = SmartListConditions(memberOfListId = 4),
                ),
            ),
        )
        library.lists.value = listOf(
            CustomList(
                id = 5,
                name = "قائمة أخرى",
                description = null,
                coverUrl = null,
                itemCount = 1,
                createdAt = 1,
                sortOrder = 0,
            ),
        )
        val viewModel = viewModel()
        viewModel.load(9L)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // Saved with a rule naming list 4; that list is gone from the hub.
        assertThat(state.definition.conditions.memberOfListId).isEqualTo(4)
        assertThat(state.memberOfListMissing).isTrue()
    }

    @Test
    fun `an episode list offers the shows being followed as chips`() = runTest(testDispatcher) {
        library.continueWatching.value = listOf(
            ContinueWatchingShow(
                mediaId = 55,
                title = "مسلسلي",
                posterPath = null,
                watchedEpisodes = 3,
                lastSeason = 1,
                lastEpisode = 3,
            ),
        )
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.EPISODES)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.shows.map { it.title }).contains("مسلسلي")
        viewModel.onShowSelect(55)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.definition.conditions.showId).isEqualTo(55)

        // Switching away from the episode scope drops the show rule with it.
        viewModel.onScopeSelect(SmartListScope.MOVIES)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.definition.conditions.showId).isNull()
    }

    @Test
    fun `a series that is not being followed can still be named by an episode list`() = runTest(testDispatcher) {
        // A finished series is gone from «أتابعها الآن», but its episodes are still on the device:
        // the picker used to be empty for it, so the rule could not be written at all (F1).
        library.continueWatching.value = emptyList()
        library.entries.value = listOf(
            LibraryEntry(
                mediaId = 77,
                mediaType = "tv",
                title = "مسلسل مكتمل",
                posterPath = null,
                backdropPath = null,
                userRating = null,
                review = null,
                isLiked = false,
                isInWatchlist = false,
                isWatched = true,
                watchedAt = 1L,
                updatedAt = 1L,
            ),
        )
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.EPISODES)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.shows.map { it.title }).contains("مسلسل مكتمل")
    }

    @Test
    fun `the rated-within window is part of the definition and of the save`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.MOVIES)
        viewModel.onNumberChange(SmartRuleField.RATED_WITHIN, "30")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.definition.conditions.ratedWithinDays).isEqualTo(30)
        viewModel.onSave()
        advanceUntilIdle()
        assertThat(smartLists.created.single().third.conditions.ratedWithinDays).isEqualTo(30)
    }

    @Test
    fun `a saved rated-within rule survives reopening the editor`() = runTest(testDispatcher) {
        val saved = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(ratedWithinDays = 30),
        )
        smartLists.kinds.value = mapOf(5L to CustomListKind.Smart(saved))
        val viewModel = viewModel()

        viewModel.load(5L)
        advanceUntilIdle()

        // The form must copy the rule back into its number box, or saving would silently drop it.
        assertThat(viewModel.uiState.value.ratedWithin).isEqualTo("30")
        assertThat(viewModel.uiState.value.definition.conditions.ratedWithinDays).isEqualTo(30)

        viewModel.onNameChange("تقييماتي الأخيرة")
        viewModel.onSave()
        advanceUntilIdle()
        assertThat(smartLists.updated.single().second.conditions.ratedWithinDays).isEqualTo(30)
    }

    @Test
    fun `unrated with a rated-within window is refused at the window field`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onUnratedOnlyChange()
        viewModel.onNumberChange(SmartRuleField.RATED_WITHIN, "30")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.fieldErrors[SmartListField.RATED_WITHIN])
            .isEqualTo(R.string.library_smart_rated_within_unrated_conflict)
        assertThat(state.canSave).isFalse()
        // Nothing was cleared to make the form saveable (D-E).
        assertThat(state.ratedWithin).isEqualTo("30")
        assertThat(state.unrated).isTrue()
    }

    @Test
    fun `not in my library with a rated-within window is refused at both fields`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onScopeSelect(SmartListScope.MOVIES)
            viewModel.onLibraryMembershipSelect(false)
            viewModel.onNumberChange(SmartRuleField.RATED_WITHIN, "30")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.fieldErrors[SmartListField.LIBRARY_MEMBERSHIP])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.fieldErrors[SmartListField.RATED_WITHIN])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.canSave).isFalse()
        }

    @Test
    fun `watching now is offered only where it can be honoured`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.SERIES)
        viewModel.onWatchStateSelect(SmartListWatchState.IN_PROGRESS)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.canSave).isTrue()

        // A film scope keeps no «أتابعها الآن»: the rule leaves with the kind.
        viewModel.onScopeSelect(SmartListScope.MOVIES)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.definition.conditions.watchState)
            .isEqualTo(SmartListWatchState.ANY)
    }

    @Test
    fun `a genre rule survives a save and clears when the kind stops carrying genres`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onScopeSelect(SmartListScope.MOVIES)
            advanceUntilIdle()

            // The chips come from the catalogue, localized, for the active kind only.
            assertThat(viewModel.uiState.value.genres.map { it.id }).containsExactly(28, 35).inOrder()
            viewModel.onGenreSelect(28)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.definition.conditions.genreIds)
                .containsExactly(28)
            assertThat(viewModel.uiState.value.name).contains("أكشن")

            viewModel.onSave()
            advanceUntilIdle()
            assertThat(smartLists.created.single().third.conditions.genreIds)
                .containsExactly(28)

            // «كل الأعمال» cannot honour a per-kind genre id: the rule leaves with the kind.
            viewModel.onScopeSelect(SmartListScope.WORKS)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.definition.conditions.genreIds).isEmpty()
            assertThat(viewModel.uiState.value.genres).isEmpty()
        }

    @Test
    fun `a genre is only offered where it can be honoured`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.MOVIES)
        viewModel.onGenreSelect(28)
        advanceUntilIdle()

        viewModel.onScopeSelect(SmartListScope.EPISODES)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.genreAvailable).isFalse()
        assertThat(state.genreIds).isEmpty()
        assertThat(state.definition.conditions.invalidFields(state.scope)).isEmpty()
    }

    /** The catalogue's localized genre list, one kind at a time. */
    private class FakeGenreSource : BrowseRepository {
        // The editor never pages a feed; this member exists to satisfy the contract.
        override fun browsePaging(filters: BrowseFilters) = error("unused")

        override suspend fun refresh(filters: BrowseFilters) = Unit

        override suspend fun genres(kind: MediaKind): List<Genre> = when (kind) {
            MediaKind.MOVIE -> listOf(Genre(28, "أكشن"), Genre(35, "كوميديا"))
            MediaKind.SERIES -> listOf(Genre(10759, "أكشن ومغامرة"))
        }

        override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> =
            emptyList()

        override suspend fun search(query: String): List<SearchResult> = emptyList()

        override suspend fun personDetail(personId: Long): PersonDetail = error("unused")
    }

    @Test
    fun `the cheap history rules reach the saved definition and drop with the scope`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onNumberChange(SmartRuleField.WATCHED_WITHIN, "٣٠")
            viewModel.onNumberChange(SmartRuleField.ADDED_WITHIN, "7")
            viewModel.onUnratedOnlyChange()
            viewModel.onReviewSelect(true)
            advanceUntilIdle()

            val conditions = viewModel.uiState.value.definition.conditions
            // Arabic-Indic digits are folded before the box is read, as everywhere else.
            assertThat(conditions.watchedWithinDays).isEqualTo(30)
            assertThat(conditions.addedWithinDays).isEqualTo(7)
            // No bound was typed, so the chip contradicts nothing here.
            assertThat(conditions.unratedOnly).isTrue()
            assertThat(conditions.maxMyRating).isNull()
            assertThat(conditions.reviewed).isTrue()
            assertThat(viewModel.uiState.value.canSave).isTrue()

            viewModel.onSave()
            advanceUntilIdle()
            assertThat(smartLists.created.single().third.conditions.addedWithinDays).isEqualTo(7)

            // Episodes have no «added» date: the box leaves with that scope, and no invalid rule
            // is left behind.
            viewModel.onScopeSelect(SmartListScope.EPISODES)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.addedWithin).isEmpty()
            assertThat(
                viewModel.uiState.value.definition.conditions
                    .invalidFields(viewModel.uiState.value.scope),
            ).isEmpty()
        }

    @Test
    fun `a contradictory pair is shown and never silently cleared`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)

        viewModel.onNumberChange(SmartRuleField.MIN_MY_RATING, "8")
        viewModel.onNumberChange(SmartRuleField.MAX_MY_RATING, "6")
        advanceUntilIdle()

        // (D-E): the boxes keep what the user typed, and the save is refused at those fields.
        assertThat(viewModel.uiState.value.minMyRating).isEqualTo("8")
        assertThat(viewModel.uiState.value.maxMyRating).isEqualTo("6")
        assertThat(viewModel.uiState.value.fieldErrors[SmartListField.MIN_MY_RATING])
            .isEqualTo(R.string.library_smart_rating_bounds_conflict)
        assertThat(viewModel.uiState.value.canSave).isFalse()

        // «غير مقيّم» on top of a bound: the chip turns on and the conflict moves to its own message.
        viewModel.onUnratedOnlyChange()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.unrated).isTrue()
        assertThat(viewModel.uiState.value.maxMyRating).isEqualTo("6")
        assertThat(viewModel.uiState.value.fieldErrors[SmartListField.MAX_MY_RATING])
            .isEqualTo(R.string.library_smart_rating_unrated_conflict)
        assertThat(viewModel.uiState.value.canSave).isFalse()
    }

    @Test
    fun `a watch window over unwatched is refused at its two fields`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)

        viewModel.onNumberChange(SmartRuleField.WATCHED_WITHIN, "30")
        viewModel.onWatchStateSelect(SmartListWatchState.UNWATCHED)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.statusConflict).isTrue()
        assertThat(viewModel.uiState.value.canSave).isFalse()
        // Nothing was erased to make the form saveable.
        assertThat(viewModel.uiState.value.watchedWithin).isEqualTo("30")
        assertThat(viewModel.uiState.value.watchState).isEqualTo(SmartListWatchState.UNWATCHED)
    }

    @Test
    fun `a window outside the accepted range blocks the save`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)

        viewModel.onNumberChange(SmartRuleField.WATCHED_WITHIN, "0")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.fieldErrors).containsKey(SmartListField.WATCHED_WITHIN)
        assertThat(viewModel.uiState.value.canSave).isFalse()
    }

    @Test
    fun `watchlist like review and watch state reach one definition and stay independent`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onScopeSelect(SmartListScope.SERIES)
            viewModel.onWatchStateSelect(SmartListWatchState.UNWATCHED)
            viewModel.onWatchlistSelect(true)
            viewModel.onLikedSelect(false)
            viewModel.onReviewSelect(false)
            advanceUntilIdle()

            val conditions = viewModel.uiState.value.definition.conditions
            assertThat(conditions.watchState).isEqualTo(SmartListWatchState.UNWATCHED)
            assertThat(conditions.inWatchlist).isTrue()
            assertThat(conditions.liked).isFalse()
            assertThat(conditions.reviewed).isFalse()
            assertThat(viewModel.uiState.value.canSave).isTrue()

            viewModel.onSave()
            advanceUntilIdle()
            val saved = smartLists.created.single().third.conditions
            assertThat(saved.inWatchlist).isTrue()
            assertThat(saved.liked).isFalse()
            assertThat(saved.reviewed).isFalse()

            // A second tap on the chosen chip clears only that dimension.
            viewModel.onLikedSelect(false)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.definition.conditions.liked).isNull()
        }

    @Test
    fun `a template fills a new list and then disappears from the untouched form`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.showTemplates).isTrue()

            viewModel.onTemplateSelect(SmartListTemplate.WATCHLIST_UNWATCHED)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.showTemplates).isFalse()
            assertThat(state.scope).isEqualTo(SmartListScope.WORKS)
            assertThat(state.watchState).isEqualTo(SmartListWatchState.UNWATCHED)
            assertThat(state.inWatchlist).isTrue()
            assertThat(state.nameEdited).isFalse()
            assertThat(state.name).isNotEqualTo("كل الأعمال")
            assertThat(state.definition.isValid).isTrue()
        }

    @Test
    fun `episodes are library-only and drop the in-library rule with the scope`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onLibraryMembershipSelect(true)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.inLibrary).isTrue()

            viewModel.onScopeSelect(SmartListScope.EPISODES)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.inLibrary).isNull()
            assertThat(viewModel.uiState.value.definition.conditions.inLibrary).isNull()

            // The removed option cannot be written back into an episode list.
            viewModel.onLibraryMembershipSelect(false)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.inLibrary).isNull()
            assertThat(viewModel.uiState.value.canSave).isTrue()
        }

    @Test
    fun `a season rule belongs to episodes and leaves with the scope`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.EPISODES)
        viewModel.onNumberChange(SmartRuleField.SEASON, "٢")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.definition.conditions.seasonNumber).isEqualTo(2)
        assertThat(state.fieldErrors).isEmpty()
        assertThat(state.canSave).isTrue()

        viewModel.onSave()
        advanceUntilIdle()
        assertThat(smartLists.created.single().third.conditions.seasonNumber).isEqualTo(2)

        viewModel.onScopeSelect(SmartListScope.SERIES)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.seasonNumber).isEmpty()
        assertThat(viewModel.uiState.value.definition.conditions.seasonNumber).isNull()
    }

    @Test
    fun `an integer box keeps only digits while a score box keeps one decimal separator`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)

            viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "٢٠٢٠ سنة")
            viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "٨٫٥.٦")
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.yearFrom).isEqualTo("2020")
            assertThat(viewModel.uiState.value.minImdb).isEqualTo("8.56")
        }

    @Test
    fun `not in my library conflicts at each library-dependent dimension`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onScopeSelect(SmartListScope.SERIES)
            viewModel.onLibraryMembershipSelect(false)
            viewModel.onWatchStateSelect(SmartListWatchState.WATCHED)
            viewModel.onWatchlistSelect(true)
            viewModel.onLikedSelect(true)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.fieldErrors[SmartListField.LIBRARY_MEMBERSHIP])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.fieldErrors[SmartListField.WATCH_STATE])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.fieldErrors[SmartListField.WATCHLIST])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.fieldErrors[SmartListField.LIKED])
                .isEqualTo(R.string.library_smart_library_conflict)
            assertThat(state.canSave).isFalse()
        }

    @Test
    fun `a season outside the range is refused at its field`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        viewModel.onScopeSelect(SmartListScope.EPISODES)
        viewModel.onNumberChange(SmartRuleField.SEASON, "1000")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.fieldErrors[SmartListField.SEASON])
            .isEqualTo(R.string.library_smart_season_error)
        assertThat(viewModel.uiState.value.canSave).isFalse()
    }

    @Test
    fun `imdb ceiling limit and sort reach the definition preview and save`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "9.0")
            viewModel.onNumberChange(SmartRuleField.MAX_IMDB, "٩٫٥")
            viewModel.onNumberChange(SmartRuleField.LIMIT, "5")
            viewModel.onSortSelect(SmartListSort.RATING)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.definition.conditions.minImdbRating).isEqualTo(9.0)
            assertThat(state.definition.conditions.maxImdbRating).isEqualTo(9.5)
            assertThat(state.definition.conditions.limit).isEqualTo(5)
            assertThat(state.canSave).isTrue()
            // The preview reads the same order the limit is taken from.
            assertThat(smartLists.previewSorts.last()).isEqualTo(SmartListSort.RATING)

            viewModel.onSave()
            advanceUntilIdle()
            val saved = smartLists.created.single().third.conditions
            assertThat(saved.maxImdbRating).isEqualTo(9.5)
            assertThat(saved.limit).isEqualTo(5)
            assertThat(smartLists.createdSorts.single()).isEqualTo(SmartListSort.RATING)
        }

    @Test
    fun `public rating sort reaches preview and save and leaves a scope without it`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onSortSelect(SmartListSort.PUBLIC_RATING)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.sort).isEqualTo(SmartListSort.PUBLIC_RATING)
            assertThat(smartLists.previewSorts.last()).isEqualTo(SmartListSort.PUBLIC_RATING)
            viewModel.onSave()
            advanceUntilIdle()
            assertThat(smartLists.createdSorts.single()).isEqualTo(SmartListSort.PUBLIC_RATING)

            viewModel.onScopeSelect(SmartListScope.CHARACTERS)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.sort).isEqualTo(SmartListSort.RELEVANCE)
        }

    @Test
    fun `a reversed imdb range and an out-of-range limit block the save`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onScopeSelect(SmartListScope.MOVIES)
            viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "9.5")
            viewModel.onNumberChange(SmartRuleField.MAX_IMDB, "9.0")
            viewModel.onNumberChange(SmartRuleField.LIMIT, "1001")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.fieldErrors[SmartListField.MIN_IMDB])
                .isEqualTo(R.string.library_smart_imdb_bounds_conflict)
            assertThat(state.fieldErrors[SmartListField.MAX_IMDB])
                .isEqualTo(R.string.library_smart_imdb_bounds_conflict)
            assertThat(state.fieldErrors[SmartListField.LIMIT])
                .isEqualTo(R.string.library_smart_limit_error)
            assertThat(state.canSave).isFalse()
        }

    @Test
    fun `a characters scope drops work-only rules and keeps its personal ones`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            viewModel.onNumberChange(SmartRuleField.YEAR_FROM, "2000")
            viewModel.onNumberChange(SmartRuleField.MIN_IMDB, "8")
            viewModel.onWatchStateSelect(SmartListWatchState.WATCHED)
            viewModel.onLibraryMembershipSelect(true)
            viewModel.onNumberChange(SmartRuleField.MIN_MY_RATING, "9")
            viewModel.onLikedSelect(true)
            viewModel.onNumberChange(SmartRuleField.LIMIT, "5")
            viewModel.onSortSelect(SmartListSort.RATING)
            advanceUntilIdle()

            viewModel.onScopeSelect(SmartListScope.CHARACTERS)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.yearFrom).isEmpty()
            assertThat(state.minImdb).isEmpty()
            assertThat(state.watchState).isEqualTo(SmartListWatchState.ANY)
            assertThat(state.inLibrary).isNull()
            // Personal rules that a manual character row carries stay.
            assertThat(state.minMyRating).isEqualTo("9")
            assertThat(state.liked).isTrue()
            assertThat(state.limit).isEqualTo("5")
            assertThat(state.sort).isEqualTo(SmartListSort.RATING)
            assertThat(state.canSave).isTrue()
            assertThat(state.definition.scope).isEqualTo(SmartListScope.CHARACTERS)
        }

    @Test
    fun `the top characters template sets the scope the cap and the rating order`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.load(null)
            advanceUntilIdle()

            viewModel.onTemplateSelect(SmartListTemplate.TOP_CHARACTERS)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.scope).isEqualTo(SmartListScope.CHARACTERS)
            assertThat(state.limit).isEqualTo("5")
            assertThat(state.sort).isEqualTo(SmartListSort.RATING)
            assertThat(state.showTemplates).isFalse()
            assertThat(state.canSave).isTrue()
        }

    @Test
    fun `the imdb range template fills both bounds`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(null)
        advanceUntilIdle()

        viewModel.onTemplateSelect(SmartListTemplate.IMDB_RANGE)
        advanceUntilIdle()

        val conditions = viewModel.uiState.value.definition.conditions
        assertThat(conditions.minImdbRating).isEqualTo(9.0)
        assertThat(conditions.maxImdbRating).isEqualTo(9.5)
        assertThat(viewModel.uiState.value.minImdb).isEqualTo("9")
        assertThat(viewModel.uiState.value.maxImdb).isEqualTo("9.5")
    }
}
