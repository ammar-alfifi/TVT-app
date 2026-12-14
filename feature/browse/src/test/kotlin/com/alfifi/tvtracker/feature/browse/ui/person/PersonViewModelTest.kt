package com.alfifi.tvtracker.feature.browse.ui.person

import androidx.paging.PagingData
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Person loads racing each other: the answer for the person no longer on screen must never land. */
@OptIn(ExperimentalCoroutinesApi::class)
class PersonViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val browse = FakePersonBrowseRepository()
    private val details = FakePersonDetailsRepository()

    private fun viewModel() = PersonViewModel(repository = browse, detailsRepository = details)

    // Regression: loading a person loads their detail and favorite flag to a settled state.
    @Test
    fun `happy path publishes the detail and the favorite flag`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        details.setFavorite(1L, favorite = true)

        viewModel.load(1L)
        runCurrent()
        assertThat(viewModel.state.value.loading).isTrue()
        assertThat(viewModel.state.value.isFavorite).isTrue()

        browse.complete(1L)
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.loading).isFalse()
        assertThat(state.error).isFalse()
        assertThat(state.detail?.person?.id).isEqualTo(1L)
        assertThat(state.isFavorite).isTrue()
    }

    // Regression: a superseded person load must never overwrite the current person.
    @Test
    fun `a new load cancels the prior detail job`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.load(1L)
        runCurrent()
        viewModel.load(2L)
        runCurrent()

        assertThat(browse.cancelled).containsExactly(1L)
    }

    // Regression: a superseded slow answer never writes, even if the fetch ignores cancellation.
    @Test
    fun `a superseded answer that ignores cancellation never writes`() = runTest(testDispatcher) {
        browse.ignoreCancellation = true
        val viewModel = viewModel()

        viewModel.load(1L)
        runCurrent()
        viewModel.load(2L)
        runCurrent()
        browse.complete(2L)
        runCurrent()
        assertThat(viewModel.state.value.detail?.person?.id).isEqualTo(2L)

        browse.complete(1L)
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.detail?.person?.id).isEqualTo(2L)
        assertThat(state.loading).isFalse()
        assertThat(state.error).isFalse()
    }

    // Regression: a failed person load is the error state, not a silent blank screen.
    @Test
    fun `a failing detail load publishes the error state`() = runTest(testDispatcher) {
        browse.failing = true
        val viewModel = viewModel()

        viewModel.load(1L)
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.loading).isFalse()
        assertThat(state.error).isTrue()
        assertThat(state.detail).isNull()
    }

    // Regression: reloading the same person without force must not refetch their detail.
    @Test
    fun `loading the same person again is a no-op without force`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.load(1L)
        runCurrent()
        browse.complete(1L)
        runCurrent()
        viewModel.load(1L)
        runCurrent()

        assertThat(browse.calls).isEqualTo(1)
    }

    // Regression: toggling favorite writes the opposite of the flag the flow currently reports.
    @Test
    fun `toggling favorite writes the opposite flag for the loaded person`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.load(1L)
        runCurrent()
        browse.complete(1L)
        runCurrent()

        viewModel.onToggleFavorite()
        runCurrent()

        assertThat(details.favoriteWrites).containsExactly(1L to true)
    }
}

/** Every person stays pending until the test completes it, so a late answer can be staged. */
private class FakePersonBrowseRepository : BrowseRepository {

    val pending = mutableMapOf<Long, CompletableDeferred<PersonDetail>>()
    val cancelled = mutableListOf<Long>()
    var ignoreCancellation = false
    var failing = false
    var calls = 0

    override suspend fun personDetail(personId: Long): PersonDetail {
        calls++
        if (failing) throw IOException("offline")
        val answer = CompletableDeferred<PersonDetail>()
        pending[personId] = answer
        return try {
            if (ignoreCancellation) {
                withContext(NonCancellable) { answer.await() }
            } else {
                answer.await()
            }
        } catch (error: CancellationException) {
            cancelled += personId
            throw error
        }
    }

    fun complete(personId: Long) {
        pending.getValue(personId).complete(
            PersonDetail(
                person = PersonSummary(
                    id = personId,
                    name = "Person $personId",
                    profilePath = null,
                    knownForDepartment = null,
                ),
                biography = null,
                birthday = null,
                placeOfBirth = null,
                credits = emptyList(),
            ),
        )
    }

    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> =
        flowOf(PagingData.empty())

    override suspend fun refresh(filters: BrowseFilters) = Unit

    override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

    override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> = emptyList()

    override suspend fun search(query: String): List<SearchResult> = emptyList()
}

/** Favorite flags backed by one flow per person, mirroring the Room-backed favorite watch. */
private class FakePersonDetailsRepository : DetailsRepository {

    private val favorites = mutableMapOf<Long, MutableStateFlow<Boolean>>()
    val favoriteWrites = mutableListOf<Pair<Long, Boolean>>()

    fun setFavorite(personId: Long, favorite: Boolean) {
        favorites.getOrPut(personId) { MutableStateFlow(false) }.value = favorite
    }

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> =
        favorites.getOrPut(personId) { MutableStateFlow(false) }

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) {
        favoriteWrites += person.id to favorite
        setFavorite(person.id, favorite)
    }

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = emptyFlow()

    override suspend fun refreshDetails(mediaType: String, mediaId: Long, force: Boolean): MediaDetails? = null

    override suspend fun season(mediaId: Long, seasonNumber: Int, force: Boolean): SeasonDetails =
        error("unused in these tests")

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
