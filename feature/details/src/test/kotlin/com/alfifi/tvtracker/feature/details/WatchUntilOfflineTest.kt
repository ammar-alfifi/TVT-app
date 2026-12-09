package com.alfifi.tvtracker.feature.details

import android.net.Uri
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.common.preference.EpisodeRatingPromptSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * «علّم ما حتى هنا» against a store that can refuse: the action reaches for a season this screen
 * never opened, and a refused fetch must leave the history untouched instead of taking the screen
 * down with its own scope.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchUntilOfflineTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = SeasonStoreFake()

    private fun viewModel() = DetailsViewModel(
        repository,
        UnusedNotifications(),
        UnusedRatings(),
        UnusedContentFilter(),
        UnusedCustomPosters(),
        UnusedPosterFiles(),
        UnusedImageChoices(),
        UnusedRatingPrompts(),
        UnusedAppPreferences(),
        UnusedSpoilerProtection(),
        UnusedSpoilerProtection(),
        // A fixed clock: «mark the season with today's date» must be a decision of the test.
        Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `watched until here writes the marks of a season the screen already holds`() =
        runTest(testDispatcher) {
            repository.refreshResult = seriesDetails()
            val viewModel = viewModel()
            viewModel.load(MEDIA_TYPE_TV, SHOW_ID)

            viewModel.onWatchUntil(episode(season = 1, number = EPISODES_PER_SEASON))

            // Every earlier episode of the season, exactly once, with the show remembered.
            val expected = (1..EPISODES_PER_SEASON).map { number -> Triple(1, number, true) }
            assertThat(repository.episodeWatchedCalls).containsExactlyElementsIn(expected).inOrder()
            assertThat(repository.rememberedTitles).containsExactly(SHOW_ID)
            // The season was already on screen, so the action never went back to the store for it.
            assertThat(repository.seasonRequests).containsExactly(1)
        }

    @Test
    fun `watched until here survives a season the store cannot answer`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.throwOnSeasonLoad = true
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, SHOW_ID)

        viewModel.onWatchUntil(episode(season = 2, number = 1))

        // The fetch was attempted and refused, the write never happened, and the screen stands.
        assertThat(repository.seasonRequests).isNotEmpty()
        assertThat(repository.episodeWatchedCalls).isEmpty()
        assertThat(repository.rememberedTitles).isEmpty()
    }

    @Test
    fun `watched until here records an announced episode too`() = runTest(testDispatcher) {
        repository.refreshResult = seriesDetails()
        repository.futureEpisodes = setOf(1 to 1)
        val viewModel = viewModel()
        viewModel.load(MEDIA_TYPE_TV, SHOW_ID)

        viewModel.onWatchUntil(episode(season = 1, number = EPISODES_PER_SEASON))

        // An air date is a display fact: the announced episode is part of the history the action
        // writes, exactly like an aired one.
        val expected = (1..EPISODES_PER_SEASON).map { number -> Triple(1, number, true) }
        assertThat(repository.episodeWatchedCalls).containsExactlyElementsIn(expected).inOrder()
    }
}

/**
 * The store behind the screen: a season answers from cache, or throws when the network is down —
 * the one case «علّم ما حتى هنا» must survive, the way a refused write already does.
 */
private class SeasonStoreFake : DetailsRepository {

    private val detailsFlow = MutableStateFlow<MediaDetails?>(null)
    private val userFlow = MutableStateFlow<UserMediaState?>(null)
    private val statesFlow = MutableStateFlow<List<EpisodeWatchState>>(emptyList())

    /** The cached aggregate `refreshDetails` hands the screen, the way Room would. */
    var refreshResult: MediaDetails? = null

    /** Makes every season fetch fail, the way a dead network or a broken cache read would. */
    var throwOnSeasonLoad = false

    /** Episodes TMDB has announced but not aired — the calendar of the fake. */
    var futureEpisodes: Set<Pair<Int, Int>> = emptySet()

    val seasonRequests = mutableListOf<Int>()
    val episodeWatchedCalls = mutableListOf<Triple<Int, Int, Boolean>>()
    val rememberedTitles = mutableListOf<Long>()

    /** The marks the screen wrote, keyed by position so the count is answerable. */
    private val watchedPositions = mutableMapOf<Pair<Int, Int>, Boolean>()

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = detailsFlow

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
        if (throwOnSeasonLoad) throw IOException("the store cannot answer season $seasonNumber")
        return SeasonDetails(
            seasonNumber = seasonNumber,
            name = null,
            overview = null,
            posterPath = null,
            episodes = (1..EPISODES_PER_SEASON).map { number ->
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
        )
    }

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = userFlow

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = outOfScope()

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = outOfScope()

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) =
        outOfScope()

    override suspend fun setRating(media: MediaSummary, rating: Double?) = outOfScope()

    override suspend fun setReview(media: MediaSummary, review: String?) = outOfScope()

    override suspend fun rememberTitle(media: MediaSummary) {
        rememberedTitles += media.mediaId
    }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = statesFlow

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
        episodeWatchedCalls += Triple(seasonNumber, episodeNumber, watched)
        watchedPositions[seasonNumber to episodeNumber] = watched
    }

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) {
        episodes.forEach { mark ->
            episodeWatchedCalls += Triple(mark.season, mark.number, watched)
            watchedPositions[mark.season to mark.number] = watched
        }
    }

    override suspend fun watchedEpisodeCount(showId: Long): Int =
        watchedPositions.values.count { it }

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
    ) = outOfScope()

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> =
        MutableStateFlow(false)

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = outOfScope()

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = null
}

/** Only the subscription surface the details screen reads; the rest of the centre is out of scope. */
private class UnusedNotifications : NotificationRepository {

    override fun observeSubscription(
        mediaId: Long,
        mediaType: String,
    ): Flow<FollowedTitle?> = MutableStateFlow(null)

    override suspend fun toggleSubscription(media: MediaSummary): Boolean = outOfScope()

    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean =
        outOfScope()

    override fun observePreferences(): Flow<NotificationPreferences> = outOfScope()

    override fun observeSubscriptions(): Flow<List<FollowedTitle>> = outOfScope()

    override suspend fun unfollow(mediaId: Long, mediaType: String) = outOfScope()

    override suspend fun updatePreferences(preferences: NotificationPreferences) = outOfScope()

    override suspend fun scan(force: Boolean): NotificationScanSummary = outOfScope()

    override suspend fun pendingForDelivery(): List<PendingNotification> = outOfScope()

    override suspend fun claim(ids: List<Long>, at: Long): List<Long> = outOfScope()

    override suspend fun markDelivered(
        ids: List<Long>,
        androidId: Int?,
        channel: String,
        at: Long,
    ) = outOfScope()

    override suspend fun createTestEvent(): NotificationEvent = outOfScope()
}

/** This contract never touches the ratings surface, so every member is out of scope. */
private class UnusedRatings : RatingsRepository {

    override suspend fun enrichBrowse(label: String, items: List<MediaSummary>) = outOfScope()

    override suspend fun resolveBrowse(items: List<MediaSummary>): Map<MediaRef, RatingValue?> =
        outOfScope()

    override suspend fun enrichLibrary(entries: List<LibraryEntry>) = outOfScope()

    override fun enrichBrowseInBackground(label: String, items: List<MediaSummary>) = outOfScope()

    override fun enrichLibraryInBackground(entries: List<LibraryEntry>) = outOfScope()

    override suspend fun rememberTitle(
        mediaType: String,
        mediaId: Long,
        imdbId: String?,
        rating: RatingValue?,
    ) = outOfScope()

    override suspend fun imdbIdFor(mediaType: String, mediaId: Long): String? = outOfScope()

    override suspend fun cachedImdbIds(items: List<MediaSummary>): Map<MediaRef, String> =
        outOfScope()

    override suspend fun ratingFor(imdbId: String, mediaType: String?): RatingValue? =
        outOfScope()

    override suspend fun episodeRatings(
        showImdbId: String,
        season: Int,
        mediaId: Long?,
        expectedEpisodeCount: Int?,
    ): Map<Int, RatingValue> = outOfScope()

    override suspend fun cachedEpisodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue> =
        outOfScope()
}

/** Quietly reports nothing hidden, because this contract never filters adults. */
private class UnusedContentFilter : ContentFilterSettings {

    override val hideAdult: StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun setHideAdult(value: Boolean) = outOfScope()
}

/** No poster overrides: the screen's collectors read an always-empty flow. */
private class UnusedCustomPosters : CustomPosterRepository {

    override val overrides: Flow<Map<String, String>> = MutableStateFlow(emptyMap())

    override suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String? =
        outOfScope()

    override suspend fun clearPoster(mediaType: String, mediaId: Long): String? = outOfScope()

    override suspend fun cloudSources(): Map<String, String> = outOfScope()
}

/** No poster file work happens on this path. */
private class UnusedPosterFiles : PosterFileStore {

    override suspend fun store(mediaType: String, mediaId: Long, uri: Uri): String? = outOfScope()

    override fun delete(url: String?) = outOfScope()
}

/** The artwork picker never opens on this path. */
private class UnusedImageChoices : ImageChoicesRepository {

    override suspend fun choices(item: ListItem): List<ImageChoice> = outOfScope()

    override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> =
        outOfScope()
}

/** The post-watch question never appears from a bulk action. */
private class UnusedRatingPrompts : EpisodeRatingPromptSettings {

    override suspend fun isPromptEnabled(): Boolean = outOfScope()

    override suspend fun setPromptEnabled(enabled: Boolean) = outOfScope()
}

private class UnusedAppPreferences : AppPreferencesSource {

    override val preferences: Flow<AppPreferences> = MutableStateFlow(AppPreferences())
}

private class UnusedSpoilerProtection : SpoilerProtectionSource, SpoilerProtectionSettings {

    override val overrides: Flow<Map<Long, Boolean>> = MutableStateFlow(emptyMap())

    override suspend fun setOverride(mediaId: Long, protect: Boolean) = outOfScope()

    override suspend fun clearOverride(mediaId: Long) = outOfScope()
}

private fun outOfScope(): Nothing = error("not used by WatchUntilOfflineTest")

private fun episode(season: Int, number: Int) = EpisodeItem(
    episodeId = season * 100L + number,
    seasonNumber = season,
    episodeNumber = number,
    name = "Episode $number",
    overview = null,
    stillPath = null,
    airDate = null,
    runtime = null,
)

private fun seriesDetails() = MediaDetails(
    mediaId = SHOW_ID,
    mediaType = MEDIA_TYPE_TV,
    title = "Breaking Bad",
    originalTitle = null,
    tagline = null,
    overview = null,
    posterPath = null,
    backdropPath = null,
    releaseDate = "2008-01-20",
    runtime = 45,
    status = "Ended",
    homepage = null,
    genres = emptyList(),
    externalIds = null,
    imdbRating = null,
    numberOfSeasons = 2,
    numberOfEpisodes = 5,
    seasons = listOf(
        SeasonSummary(
            seasonNumber = 1,
            name = "Season 1",
            overview = null,
            posterPath = null,
            airDate = null,
            episodeCount = EPISODES_PER_SEASON,
        ),
        SeasonSummary(
            seasonNumber = 2,
            name = "Season 2",
            overview = null,
            posterPath = null,
            airDate = null,
            episodeCount = EPISODES_PER_SEASON,
        ),
    ),
    cast = emptyList(),
    crew = emptyList(),
    videos = emptyList(),
    images = emptyList(),
    recommendations = emptyList(),
    providers = emptyList(),
    networks = emptyList(),
    fetchedAt = 1L,
)

private const val SHOW_ID = 1396L
private const val MEDIA_TYPE_TV = "tv"
private const val EPISODES_PER_SEASON = 2
private const val FUTURE_AIR_DATE = "2999-01-01"
