package com.alfifi.tvtracker.feature.explore

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.DEFAULT_EXPLORE_SECTION_TYPES
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationFeed
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationReason
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import timber.log.Timber
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeExploreRepository()

    private fun viewModel() = ExploreViewModel(repository, FakeAppPreferencesSource())

    @Test
    fun `the first load shows skeletons until the whole feed arrives`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        assertThat(viewModel.uiState.value.loading).isTrue()
        assertThat(viewModel.uiState.value.sections).isEmpty()

        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.refreshing).isFalse()
        assertThat(state.sections).hasSize(DEFAULT_EXPLORE_SECTION_TYPES.size)
        assertThat(state.hero).isNotNull()
    }

    @Test
    fun `the default presentation never shows the anime-only sections`() = runTest(testDispatcher) {
        // Regression: mapping over `ExploreSectionType.entries` appended ANIME_FILMS and
        // SEASONAL_ANIME as permanently-failed rows at the foot of every default feed.
        val viewModel = viewModel()
        val withAnimeSections = feed() + listOf(
            ExploreSection(ExploreSectionType.ANIME_FILMS, listOf(media(900))),
            ExploreSection(ExploreSectionType.SEASONAL_ANIME, listOf(media(901))),
        )

        repository.publish(MediaKind.MOVIE, withAnimeSections)
        runCurrent()

        val types = viewModel.uiState.value.sections.map { it.type }
        assertThat(types).containsExactlyElementsIn(DEFAULT_EXPLORE_SECTION_TYPES).inOrder()
    }

    @Test
    fun `the reason of a pick is what the sheet shows`() = runTest(testDispatcher) {
        val pick = recommendation(7)
        repository.recommendationFeed = RecommendationFeed(true, listOf(pick))
        val viewModel = viewModel()
        runCurrent()

        viewModel.onShowReason(viewModel.uiState.value.recommendations.items.single())

        assertThat(viewModel.uiState.value.reasonSheet?.media?.mediaId).isEqualTo(7L)

        viewModel.onDismissReason()

        assertThat(viewModel.uiState.value.reasonSheet).isNull()
    }

    @Test
    fun `hiding a pick removes it at once and announces it with its undo`() = runTest(testDispatcher) {
        repository.recommendationFeed = RecommendationFeed(true, listOf(recommendation(7), recommendation(8)))
        val viewModel = viewModel()
        runCurrent()

        viewModel.onShowReason(viewModel.uiState.value.recommendations.items.first())
        viewModel.onHideRecommendation(viewModel.uiState.value.recommendations.items.first())
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.recommendations.items.map { it.media.mediaId }).containsExactly(8L)
        assertThat(state.reasonSheet).isNull()
        assertThat(state.message).isEqualTo(ExploreMessage.RecommendationHidden("movie", 7L))
        assertThat(repository.hidden).containsExactly("movie:7")
    }

    @Test
    fun `undo restores the pick and clears the message`() = runTest(testDispatcher) {
        repository.recommendationFeed = RecommendationFeed(true, listOf(recommendation(7), recommendation(8)))
        val viewModel = viewModel()
        runCurrent()
        viewModel.onHideRecommendation(viewModel.uiState.value.recommendations.items.first())
        runCurrent()

        viewModel.onUndoHide("movie", 7L)
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.message).isNull()
        assertThat(repository.hidden).isEmpty()
        assertThat(state.recommendations.items.map { it.media.mediaId }).containsExactly(7L, 8L)
    }

    @Test
    fun `switching back to a loaded kind shows its rows instead of a skeleton`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val movies = feed()
        repository.publish(MediaKind.MOVIE, movies)
        runCurrent()

        viewModel.onKindSelected(MediaKind.SERIES)
        assertThat(viewModel.uiState.value.loading).isTrue()

        repository.publish(MediaKind.SERIES, feed())
        runCurrent()
        assertThat(viewModel.uiState.value.loading).isFalse()

        viewModel.onKindSelected(MediaKind.MOVIE)

        val cached = viewModel.uiState.value
        assertThat(cached.kind).isEqualTo(MediaKind.MOVIE)
        assertThat(cached.loading).isFalse()
        assertThat(cached.sections.first().items).isEqualTo(movies.first().items)
        // The rows are on screen while the reload runs behind them.
        assertThat(cached.refreshing).isTrue()
    }

    @Test
    fun `a refresh keeps the rows and raises the pull indicator`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()

        viewModel.refresh()

        val refreshing = viewModel.uiState.value
        assertThat(refreshing.loading).isFalse()
        assertThat(refreshing.refreshing).isTrue()
        assertThat(refreshing.sections).isNotEmpty()

        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()
        assertThat(viewModel.uiState.value.refreshing).isFalse()
    }

    @Test
    fun `a failed refresh keeps the rows and asks for a message`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()

        repository.failure = IOException("offline")
        viewModel.refresh()
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.sections).isNotEmpty()
        assertThat(state.failed).isFalse()
        assertThat(state.refreshing).isFalse()
        assertThat(state.refreshFailed).isTrue()

        viewModel.onRefreshFailureDismissed()
        assertThat(viewModel.uiState.value.refreshFailed).isFalse()
    }

    @Test
    fun `a failed first load shows the retry state`() = runTest(testDispatcher) {
        repository.failure = IOException("offline")

        val viewModel = viewModel()
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.failed).isTrue()
        assertThat(state.sections).isEmpty()
        assertThat(state.refreshFailed).isFalse()
    }

    @Test
    fun `recommendations load independently from the editorial feed`() = runTest(testDispatcher) {
        repository.recommendationFeed = RecommendationFeed(
            personalized = true,
            items = listOf(recommendation(901)),
        )

        val viewModel = viewModel()
        runCurrent()

        assertThat(viewModel.uiState.value.recommendations.loading).isFalse()
        assertThat(viewModel.uiState.value.recommendations.items.map { it.media.mediaId })
            .containsExactly(901L)
        assertThat(repository.recommendationRequests.map { it.first }).containsExactly(MediaKind.MOVIE)

        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()
        assertThat(viewModel.uiState.value.sections).isNotEmpty()
    }

    @Test
    fun `a recommendation failure does not fail the editorial feed`() = runTest(testDispatcher) {
        repository.recommendationFailure = IOException("offline")

        val viewModel = viewModel()
        runCurrent()

        assertThat(viewModel.uiState.value.recommendations.failed).isTrue()
        assertThat(viewModel.uiState.value.recommendations.loading).isFalse()
        assertThat(viewModel.uiState.value.failed).isFalse()

        repository.publish(MediaKind.MOVIE, feed())
        runCurrent()
        assertThat(viewModel.uiState.value.sections).isNotEmpty()
        assertThat(viewModel.uiState.value.failed).isFalse()
    }

    @Test
    fun `retrying recommendations does not reload the editorial feed`() = runTest(testDispatcher) {
        repository.recommendationFailure = IOException("offline")
        val viewModel = viewModel()
        runCurrent()
        repository.feedRequests.clear()
        repository.recommendationRequests.clear()
        repository.recommendationFailure = null
        repository.recommendationFeed = RecommendationFeed(false, listOf(recommendation(902)))

        viewModel.onRetryRecommendations()
        runCurrent()

        assertThat(repository.recommendationRequests.map { it.first }).containsExactly(MediaKind.MOVIE)
        assertThat(repository.feedRequests).isEmpty()
        assertThat(viewModel.uiState.value.recommendations.items.map { it.media.mediaId })
            .containsExactly(902L)
        assertThat(viewModel.uiState.value.recommendations.failed).isFalse()
    }

    @Test
    fun `a broken preference stream is reported instead of escaping the scope`() = runTest(testDispatcher) {
        val warnings = RecordingTree()
        Timber.plant(warnings)
        try {
            ExploreViewModel(repository, FailingAppPreferencesSource())
            runCurrent()

            assertThat(warnings.messages.any { it.contains("تفضيلات اللغة") }).isTrue()
        } finally {
            Timber.uproot(warnings)
        }
    }

    @Test
    fun `a section the feed skipped is marked failed, not empty`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        repository.publish(MediaKind.MOVIE, feed().take(DELIVERED_SECTIONS))
        runCurrent()

        val sections = viewModel.uiState.value.sections
        assertThat(sections).hasSize(DEFAULT_EXPLORE_SECTION_TYPES.size)
        assertThat(sections.count { it.failed }).isEqualTo(DEFAULT_EXPLORE_SECTION_TYPES.size - DELIVERED_SECTIONS)
        assertThat(sections.filter { it.failed }.all { it.items.isEmpty() }).isTrue()
        assertThat(viewModel.uiState.value.failed).isFalse()
    }

    @Test
    fun `a ranking keeps its own order even when the same titles appear higher up`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        // «أشهر الأعمال» and «الأعلى تقييماً» are two orderings of the same universe: the position
        // is the information, so neither may be trimmed against the other.
        val shared = listOf(media(1), media(2), media(3))
        repository.publish(
            MediaKind.MOVIE,
            listOf(
                ExploreSection(ExploreSectionType.TOP_VOTED, shared),
                ExploreSection(ExploreSectionType.TOP_RATED, shared.reversed()),
            ),
        )
        runCurrent()

        val sections = viewModel.uiState.value.sections.associateBy { it.type }
        assertThat(sections.getValue(ExploreSectionType.TOP_VOTED).items.map { it.mediaId })
            .containsExactly(1L, 2L, 3L).inOrder()
        assertThat(sections.getValue(ExploreSectionType.TOP_RATED).items.map { it.mediaId })
            .containsExactly(3L, 2L, 1L).inOrder()
    }

    @Test
    fun `the editorial sections still show a title only once`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val repeated = media(9)
        repository.publish(
            MediaKind.MOVIE,
            listOf(
                ExploreSection(ExploreSectionType.TRENDING, listOf(repeated, media(10))),
                ExploreSection(ExploreSectionType.NEW_RELEASES, listOf(repeated, media(11))),
            ),
        )
        runCurrent()

        val sections = viewModel.uiState.value.sections.associateBy { it.type }
        assertThat(sections.getValue(ExploreSectionType.TRENDING).items.map { it.mediaId })
            .containsExactly(9L, 10L).inOrder()
        assertThat(sections.getValue(ExploreSectionType.NEW_RELEASES).items.map { it.mediaId })
            .containsExactly(11L)
    }

    /** One row per section, with distinct ids so the feed's de-duplication keeps every item. */
    private fun feed(): List<ExploreSection> = DEFAULT_EXPLORE_SECTION_TYPES.mapIndexed { index, type ->
        ExploreSection(
            type = type,
            items = (FIRST_ID..LAST_ID).map { offset -> media(index * IDS_PER_SECTION + offset.toLong()) },
        )
    }

    private fun media(id: Long) = MediaSummary(
        mediaId = id,
        mediaType = "movie",
        title = "T$id",
        originalTitle = null,
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = "2024-01-01",
    )

    private fun recommendation(id: Long) = Recommendation(
        media = media(id),
        reason = RecommendationReason.Trending,
        score = 1.0,
    )

    private companion object {
        const val DELIVERED_SECTIONS = 2
        const val IDS_PER_SECTION = 10
        const val FIRST_ID = 1
        const val LAST_ID = 3
    }
}

private class FakeExploreRepository : ExploreRepository {

    private val streams = mutableMapOf<MediaKind, MutableSharedFlow<List<ExploreSection>>>()
    val feedRequests = mutableListOf<MediaKind>()
    val recommendationRequests = mutableListOf<Pair<MediaKind, Int>>()

    /** When set, the next collection fails at once — the shape of a dead connection. */
    var failure: Throwable? = null
    var recommendationFailure: Throwable? = null
    var recommendationFeed = RecommendationFeed(false, emptyList())
    val hidden = mutableSetOf<String>()

    override fun feed(kind: MediaKind): Flow<List<ExploreSection>> = flow {
        feedRequests += kind
        failure?.let { throw it }
        emitAll(stream(kind))
    }

    override suspend fun recommendations(kind: MediaKind, limit: Int): RecommendationFeed {
        recommendationRequests += kind to limit
        recommendationFailure?.let { throw it }
        val visible = recommendationFeed.items
            .filterNot { "${it.media.mediaType}:${it.media.mediaId}" in hidden }
        return recommendationFeed.copy(items = visible.take(limit))
    }

    override suspend fun hideRecommendation(mediaType: String, mediaId: Long) {
        hidden += "$mediaType:$mediaId"
    }

    override suspend fun restoreRecommendation(mediaType: String, mediaId: Long) {
        hidden -= "$mediaType:$mediaId"
    }

    suspend fun publish(kind: MediaKind, sections: List<ExploreSection>) {
        stream(kind).emit(sections)
    }

    private fun stream(kind: MediaKind): MutableSharedFlow<List<ExploreSection>> =
        streams.getOrPut(kind) { MutableSharedFlow(extraBufferCapacity = STREAM_BUFFER) }
}

private class FailingAppPreferencesSource : AppPreferencesSource {
    override val preferences: Flow<AppPreferences> = flow {
        emit(AppPreferences())
        throw IOException("datastore")
    }
}

private class RecordingTree : Timber.Tree() {
    val messages = mutableListOf<String>()

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        messages += message
    }
}

private class FakeAppPreferencesSource : AppPreferencesSource {
    override val preferences: Flow<AppPreferences> = MutableStateFlow(AppPreferences())
}

private const val STREAM_BUFFER = 8
