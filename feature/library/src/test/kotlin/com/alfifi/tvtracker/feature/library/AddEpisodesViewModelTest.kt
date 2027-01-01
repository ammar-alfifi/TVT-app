package com.alfifi.tvtracker.feature.library

import androidx.paging.PagingData
import androidx.test.core.app.ApplicationProvider
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The episode picker end-to-end (show -> season -> episodes -> confirm) at the ViewModel seam.
 *
 * Season and episode names are non-blank on purpose: the ViewModel only asks the `Context` for a
 * default title when the listing leaves one blank, and `Context.getString` is final over the
 * stubbed JVM `Resources` (see AndroidNotificationRendererTest). The one string it always asks
 * for on a successful confirm is the added-count plural, answered by Robolectric's real
 * merged resources (this class runs under Robolectric for exactly that reason; the stubbed
 * JVM `Resources` is final and cannot be subclassed or faked).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddEpisodesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val details = FakeEpisodesDetailsRepository()

    private fun viewModel(repository: LibraryRepository = library): AddEpisodesViewModel {
        val viewModel = AddEpisodesViewModel(
            library = repository,
            browse = FakeEpisodesBrowseRepository(),
            details = details,
            context = ApplicationProvider.getApplicationContext(),
        )
        viewModel.bind(LIST_ID)
        testDispatcher.scheduler.advanceUntilIdle()
        return viewModel
    }

    /** Opens show 1396 at its episodes step; episode 2 is wired as already in the list. */
    private fun episodesViewModel(
        repository: LibraryRepository = library,
    ): AddEpisodesViewModel {
        library.listItems.value = mapOf(
            LIST_ID to listOf(
                libraryItem(mediaId = SHOW_ID, position = 0, mediaType = "tv", title = "Breaking Bad"),
                libraryItem(
                    mediaId = SHOW_ID,
                    position = 1,
                    mediaType = "tv",
                    title = "Pilot",
                ).copy(itemKey = "tv:$SHOW_ID:s1:e2"),
            ),
        )
        val viewModel = viewModel(repository)
        viewModel.onPickShow(EpisodeShowOption(mediaId = SHOW_ID, title = "Breaking Bad"))
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onPickSeason(
            viewModel.uiState.value.seasons.firstOrNull { it.number == 1 }
                ?: EpisodeSeasonOption(number = 1, title = "Season 1", episodeCount = 3),
        )
        testDispatcher.scheduler.advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `an unsealed season shows its dense episode count`() = runTest(testDispatcher) {
        details.seasonsOverride = listOf(
            SeasonSummary(
                seasonNumber = 0,
                name = "Specials",
                overview = null,
                posterPath = null,
                airDate = null,
                episodeCount = 300,
                numbers = emptyList(),
            ),
        )
        val viewModel = viewModel()

        viewModel.onPickShow(EpisodeShowOption(mediaId = SHOW_ID, title = "Breaking Bad"))
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.seasons.single().episodeCount).isEqualTo(300)
    }

    // Regression: confirming adds the chosen episodes, marks them added and clears the selection.
    @Test
    fun `confirm adds the chosen episodes and marks them added`() = runTest(testDispatcher) {
        val viewModel = episodesViewModel()

        viewModel.onToggleEpisode(1)
        viewModel.onToggleEpisode(3)
        viewModel.onConfirm()
        advanceUntilIdle()

        assertThat(library.addedItems.map { it.second.first.itemKey })
            .containsExactly("tv:$SHOW_ID:s1:e1", "tv:$SHOW_ID:s1:e3")
            .inOrder()
        val state = viewModel.uiState.value
        assertThat(state.selected).isEmpty()
        assertThat(state.episodes.filter { it.added }.map { it.number }).containsExactly(1, 2, 3).inOrder()
        assertThat(state.message).isNotNull()
        assertThat(state.messageFailed).isFalse()
    }

    // Regression: an episode already in the list is shown as added and can never be re-selected.
    @Test
    fun `an already added episode is marked and toggling it is a no-op`() = runTest(testDispatcher) {
        val viewModel = episodesViewModel()

        assertThat(viewModel.uiState.value.episodes.map { it.number to it.added })
            .containsExactly(1 to false, 2 to true, 3 to false)
            .inOrder()

        viewModel.onToggleEpisode(2)

        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    // Regression: toggling an episode in and out keeps the selection in step with the taps.
    @Test
    fun `toggling an episode selects then deselects it`() = runTest(testDispatcher) {
        val viewModel = episodesViewModel()

        viewModel.onToggleEpisode(1)
        assertThat(viewModel.uiState.value.selected).containsExactly(1)

        viewModel.onToggleEpisode(1)
        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    // Regression: select-all picks every not-yet-added episode, and again clears the selection.
    @Test
    fun `select all picks the selectable episodes and toggles back to none`() = runTest(testDispatcher) {
        val viewModel = episodesViewModel()

        viewModel.onSelectAll()
        assertThat(viewModel.uiState.value.selected).containsExactly(1, 3).inOrder()

        viewModel.onSelectAll()
        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    // Regression: confirming with nothing selected must not write anything to the list.
    @Test
    fun `confirm with an empty selection adds nothing`() = runTest(testDispatcher) {
        val viewModel = episodesViewModel()

        viewModel.onConfirm()
        advanceUntilIdle()

        assertThat(library.addedItems).isEmpty()
    }

    // Regression: two rapid confirms while the first write is in flight issue exactly one addItems call.
    @Test
    fun `two rapid confirms issue exactly one addItems call`() = runTest(testDispatcher) {
        val gated = GatedLibraryRepository(library)
        gated.gateAddItems = true
        val viewModel = episodesViewModel(repository = gated)
        viewModel.onToggleEpisode(1)

        viewModel.onConfirm()
        advanceUntilIdle()
        viewModel.onConfirm()
        advanceUntilIdle()
        assertThat(gated.addItemsCalls).isEqualTo(1)

        gated.releaseAddItems()
        advanceUntilIdle()

        assertThat(gated.addItemsCalls).isEqualTo(1)
        assertThat(library.addedItems.map { it.second.first.itemKey })
            .containsExactly("tv:$SHOW_ID:s1:e1")
        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    // Regression: a stale second confirm must not land after the first completes and selection changes.
    @Test
    fun `stale second confirm does not overwrite the post-confirm selection`() =
        runTest(testDispatcher) {
            val gated = GatedLibraryRepository(library)
            gated.gateAddItems = true
            val viewModel = episodesViewModel(repository = gated)
            viewModel.onToggleEpisode(1)
            viewModel.onConfirm()
            advanceUntilIdle()
            viewModel.onConfirm()
            advanceUntilIdle()

            gated.releaseAddItems()
            advanceUntilIdle()
            viewModel.onToggleEpisode(3)
            advanceUntilIdle()

            assertThat(gated.addItemsCalls).isEqualTo(1)
            assertThat(library.addedItems.map { it.second.first.itemKey })
                .containsExactly("tv:$SHOW_ID:s1:e1")
            val state = viewModel.uiState.value
            assertThat(state.selected).containsExactly(3)
            assertThat(state.episodes.filter { it.added }.map { it.number })
                .containsExactly(1, 2).inOrder()
        }

    // Regression: two rapid add-season taps while the first write is in flight issue one addToList call.
    @Test
    fun `two rapid add-season taps issue exactly one addToList call`() = runTest(testDispatcher) {
        val gated = GatedLibraryRepository(library)
        gated.gateAddToList = true
        val viewModel = viewModel(repository = gated)
        viewModel.onPickShow(EpisodeShowOption(mediaId = SHOW_ID, title = "Breaking Bad"))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.seasons.first { it.number == 1 }.added).isFalse()

        viewModel.onAddSeason(1)
        advanceUntilIdle()
        viewModel.onAddSeason(1)
        advanceUntilIdle()
        assertThat(gated.addToListCalls).isEqualTo(1)

        gated.releaseAddToList()
        advanceUntilIdle()

        assertThat(gated.addToListCalls).isEqualTo(1)
        assertThat(library.added).containsExactly(7L to "tv:$SHOW_ID:s1")
        assertThat(viewModel.uiState.value.seasons.first { it.number == 1 }.added).isTrue()
    }

    /** Delegates to the shared fake but holds each write open until the test releases its gate. */
    private class GatedLibraryRepository(
        private val delegate: FakeLibraryRepository,
    ) : LibraryRepository by delegate {

        var gateAddItems = false
        var gateAddToList = false
        var addItemsCalls = 0
        var addToListCalls = 0
        private val addItemsGate = CompletableDeferred<Unit>()
        private val addToListGate = CompletableDeferred<Unit>()

        override suspend fun addItems(
            listId: Long,
            items: List<Pair<ListItemRef, ListItemSnapshot>>,
            afterKey: String?,
        ) {
            addItemsCalls++
            if (gateAddItems) addItemsGate.await()
            delegate.addItems(listId, items, afterKey)
        }

        override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) {
            addToListCalls++
            if (gateAddToList) addToListGate.await()
            delegate.addToList(listId, ref, snapshot)
        }

        fun releaseAddItems() {
            addItemsGate.complete(Unit)
        }

        fun releaseAddToList() {
            addToListGate.complete(Unit)
        }
    }

    // Regression: bind tracks its existing-keys load, so a second bind cancels the first load
    // instead of letting list A's keys land in list B's sheet (the search/load jobs already did).
    @Test
    fun `a second bind cancels the first existing-keys load`() = runTest(testDispatcher) {
        val gated = GatedExistingKeysRepository(library)
        val viewModel = AddEpisodesViewModel(
            library = gated,
            browse = FakeEpisodesBrowseRepository(),
            details = details,
            context = ApplicationProvider.getApplicationContext(),
        )

        viewModel.bind(7L)
        advanceUntilIdle()
        assertThat(gated.startedLoads).isEqualTo(1)
        assertThat(gated.cancelledLoads).isEqualTo(0)

        viewModel.bind(8L)
        advanceUntilIdle()
        assertThat(gated.startedLoads).isEqualTo(2)
        assertThat(gated.cancelledLoads).isEqualTo(1)

        gated.release()
        advanceUntilIdle()
        assertThat(gated.cancelledLoads).isEqualTo(1)
    }

    /** Delegates to the shared fake but holds the existing-keys load open until released. */
    private class GatedExistingKeysRepository(
        private val delegate: FakeLibraryRepository,
    ) : LibraryRepository by delegate {

        var startedLoads = 0
        var cancelledLoads = 0
        private val gate = CompletableDeferred<Unit>()

        override suspend fun existingItemKeys(listId: Long): Set<String> {
            startedLoads++
            try {
                gate.await()
            } catch (error: CancellationException) {
                cancelledLoads++
                throw error
            }
            return delegate.existingItemKeys(listId)
        }

        fun release() {
            gate.complete(Unit)
        }
    }

    /** Search is not under test here; the picker is driven straight to a show. */
    private class FakeEpisodesBrowseRepository : BrowseRepository {

        override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> = error("unused")

        override suspend fun refresh(filters: BrowseFilters) = Unit

        override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

        override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> = emptyList()

        override suspend fun search(query: String): List<SearchResult> = emptyList()

        override suspend fun personDetail(personId: Long): PersonDetail = error("unused")
    }

    /** One named season of three numbered episodes, mirroring the spine-plus-listing shape. */
    private class FakeEpisodesDetailsRepository : DetailsRepository {

        /** Wired by a test that needs an unsealed or special season shape. */
        var seasonsOverride: List<SeasonSummary>? = null

        override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = flowOf(null)

        override suspend fun refreshDetails(
            mediaType: String,
            mediaId: Long,
            force: Boolean,
        ): MediaDetails? = MediaDetails(
            mediaId = mediaId,
            mediaType = mediaType,
            title = "Breaking Bad",
            originalTitle = null,
            tagline = null,
            overview = null,
            posterPath = null,
            backdropPath = null,
            releaseDate = "2008-01-20",
            runtime = null,
            status = null,
            homepage = null,
            genres = emptyList(),
            externalIds = null,
            imdbRating = null,
            numberOfSeasons = 1,
            numberOfEpisodes = 3,
            seasons = seasonsOverride ?: listOf(
                SeasonSummary(
                    seasonNumber = 1,
                    name = "Season 1",
                    overview = null,
                    posterPath = null,
                    airDate = null,
                    episodeCount = 3,
                    numbers = listOf(1, 2, 3),
                ),
            ),
            cast = emptyList(),
            crew = emptyList(),
            videos = emptyList(),
            images = emptyList(),
            recommendations = emptyList(),
            providers = emptyList(),
            networks = emptyList(),
            fetchedAt = 0L,
        )

        override suspend fun season(
            mediaId: Long,
            seasonNumber: Int,
            force: Boolean,
        ): SeasonDetails = SeasonDetails(
            seasonNumber = seasonNumber,
            name = "Season 1",
            overview = null,
            posterPath = null,
            episodes = (1..3).map { number ->
                EpisodeItem(
                    episodeId = number.toLong(),
                    seasonNumber = seasonNumber,
                    episodeNumber = number,
                    name = "Episode $number",
                    overview = null,
                    stillPath = "/still-$number.jpg",
                    airDate = "2008-01-20",
                    runtime = null,
                )
            },
            numbers = listOf(1, 2, 3),
        )

        override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = emptyFlow()

        override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = error("unused")

        override suspend fun setLiked(media: MediaSummary, liked: Boolean) = error("unused")

        override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) = error("unused")

        override suspend fun setRating(media: MediaSummary, rating: Double?) = error("unused")

        override suspend fun setReview(media: MediaSummary, review: String?) = error("unused")

        override suspend fun rememberTitle(media: MediaSummary) = Unit

        override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = emptyFlow()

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
        ) = error("unused")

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
        ) = error("unused")

        override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = flowOf(false)

        override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = error("unused")

        override suspend fun parentsGuide(imdbId: String): ParentsGuide? = null

        override suspend fun setEpisodesWatched(
            showId: Long,
            mediaType: String,
            episodes: List<EpisodeMark>,
            watched: Boolean,
            watchedAt: Long?,
        ) = Unit

        override suspend fun watchedEpisodeCount(showId: Long): Int = 0
    }

    private companion object {
        const val LIST_ID = 7L
        const val SHOW_ID = 1396L
    }
}
