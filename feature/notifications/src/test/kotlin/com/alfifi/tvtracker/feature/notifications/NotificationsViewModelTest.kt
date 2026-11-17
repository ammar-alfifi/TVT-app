package com.alfifi.tvtracker.feature.notifications

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.notification.EpisodeRef
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import com.alfifi.tvtracker.core.notifications.NotificationTray
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import com.alfifi.tvtracker.core.domain.notification.NotificationKind as Kind

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeNotificationRepository()
    private val schedule = FakeSchedule()
    private val tester = FakeTestSender()
    private val tray = FakeTray()
    private val details = FakeDetailsRepository()

    private fun viewModel() = NotificationsViewModel(
        repository = repository,
        details = details,
        scheduler = schedule,
        tester = tester,
        tray = tray,
    )

    @Test
    fun `exposes the inbox and its unread count`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false),
            item(2, Kind.BACKLOG, read = true),
        )
        val viewModel = viewModel()
        observe(viewModel)

        assertThat(viewModel.uiState.value.items).hasSize(2)
        assertThat(viewModel.uiState.value.unreadCount).isEqualTo(1)
    }

    @Test
    fun `a broken inbox flow shows a load failure instead of an empty screen`() = runTest(testDispatcher) {
        repository.inboxFailure = IllegalStateException("corrupt inbox")
        val viewModel = viewModel()
        observe(viewModel)

        assertThat(viewModel.uiState.value.failed).isTrue()
    }

    @Test
    fun `retrying reloads the inbox after a load failure`() = runTest(testDispatcher) {
        repository.inboxFailure = IllegalStateException("corrupt inbox")
        val viewModel = viewModel()
        observe(viewModel)
        assertThat(viewModel.uiState.value.failed).isTrue()

        repository.inboxFailure = null
        repository.inbox.value = listOf(item(1, Kind.NEW_EPISODE, read = false))
        viewModel.onRetry()

        assertThat(viewModel.uiState.value.failed).isFalse()
        assertThat(viewModel.uiState.value.items).hasSize(1)
    }

    @Test
    fun `filtering narrows the inbox by category and unread`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false),
            item(2, Kind.FAVORITE_WORK, read = false),
            item(3, Kind.BACKLOG, read = true),
        )
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onFilterSelect(NotificationFilter.EPISODES)
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L)

        viewModel.onFilterSelect(NotificationFilter.UNREAD)
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L, 2L)

        viewModel.onFilterSelect(NotificationFilter.REMINDERS)
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(3L)
    }

    @Test
    fun `check now emits the result and clears the busy flag`() = runTest(testDispatcher) {
        schedule.result = NotificationCheckResult.Success(posted = 2, discovered = 3)
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.onCheckNow()
            assertThat(awaitItem()).isEqualTo(
                NotificationsEvent.CheckFinished(NotificationCheckResult.Success(2, 3)),
            )
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(schedule.runs).isEqualTo(1)
        assertThat(viewModel.uiState.value.checking).isFalse()
    }

    @Test
    fun `sending a test emits its result`() = runTest(testDispatcher) {
        tester.result = TestNotificationResult.Posted
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.onSendTest()
            assertThat(awaitItem()).isEqualTo(
                NotificationsEvent.TestFinished(TestNotificationResult.Posted),
            )
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(tester.runs).isEqualTo(1)
        assertThat(viewModel.uiState.value.sendingTest).isFalse()
    }

    @Test
    fun `opening an unread row marks it read`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onOpen(item(7, Kind.NEW_EPISODE, read = false))

        assertThat(repository.readIds).containsExactly(7L)
        assertThat(tray.cancelled).containsExactly(7L)
    }

    @Test
    fun `opening a read row writes nothing`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onOpen(item(8, Kind.NEW_EPISODE, read = true))

        assertThat(repository.readIds).isEmpty()
    }

    @Test
    fun `mark watched writes the episode and marks the row read`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val row = item(4, Kind.NEW_EPISODE, read = false)

        viewModel.onAction(row, NotificationAction.MARK_WATCHED)

        val watched = details.episodes.single()
        assertThat(watched.showId).isEqualTo(11L)
        assertThat(watched.season).isEqualTo(2)
        assertThat(watched.episode).isEqualTo(5)
        assertThat(repository.readIds).containsExactly(4L)
    }

    @Test
    fun `snooze hides the row for a day`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onSnooze(item(5, Kind.BACKLOG, read = false))

        assertThat(repository.snoozed.single().first).isEqualTo(5L)
        assertThat(repository.snoozed.single().second).isEqualTo(24 * 60 * 60 * 1000L)
    }

    @Test
    fun `settings changes are written through`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onEnabledChange(false)
        viewModel.onToggleKind(Kind.BACKLOG, false)
        viewModel.onDailyLimitChange(3)
        viewModel.onScanIntervalChange(99)
        viewModel.onQuietStartHour(21)
        viewModel.onQuietEndHour(7)

        val saved = repository.saved.last()
        assertThat(saved.enabled).isFalse()
        assertThat(saved.kinds[Kind.BACKLOG]).isFalse()
        assertThat(saved.dailyLimit).isEqualTo(3)
        assertThat(saved.scanIntervalHours).isEqualTo(24)
        assertThat(saved.quietHours.startMinute).isEqualTo(21 * 60)
        assertThat(saved.quietHours.endMinute).isEqualTo(7 * 60)
    }

    @Test
    fun `clear and delete delegate to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onClearUnread()
        viewModel.onDelete(9)
        viewModel.onClearInbox()

        assertThat(repository.markedAll).isTrue()
        assertThat(repository.deletedIds).containsExactly(9L)
        assertThat(repository.cleared).isTrue()
        assertThat(tray.cancelledAll).isTrue()
    }

    private fun TestScope.observe(viewModel: NotificationsViewModel) {
        backgroundScope.launch(testDispatcher) { viewModel.uiState.collect { } }
    }

    private fun item(
        id: Long,
        kind: Kind,
        read: Boolean,
    ): InboxNotification = InboxNotification(
        id = id,
        eventKey = "event_$id",
        kind = kind,
        title = "title",
        body = "body",
        mediaId = 11,
        mediaType = "tv",
        posterPath = null,
        priority = NotificationPriority.NORMAL,
        createdAt = 0,
        readAt = if (read) 1L else null,
        snoozedUntil = null,
        deliveredAt = null,
        episode = EpisodeRef(id = 300, title = "ep", season = 2, number = 5, seasonTotal = 8),
    )
}

private class FakeSchedule : NotificationSchedule {
    var result: NotificationCheckResult = NotificationCheckResult.Success(0, 0)
    var runs = 0

    override fun sync(
        preferences: NotificationPreferences,
        subscriptions: List<NotificationSubscription>,
    ) = Unit

    override fun cancel() = Unit

    override suspend fun runCheckNow(): NotificationCheckResult {
        runs += 1
        return result
    }
}

private class FakeTestSender : NotificationTestSender {
    var result: TestNotificationResult = TestNotificationResult.Posted
    var runs = 0

    override suspend fun send(): TestNotificationResult {
        runs += 1
        return result
    }
}

private class FakeTray : NotificationTray {
    val cancelled = mutableListOf<Long>()
    var cancelledAll = false

    override fun cancel(id: Long) {
        cancelled += id
    }

    override fun cancelAll() {
        cancelledAll = true
    }
}

private class FakeNotificationRepository : NotificationRepository {
    val inbox = MutableStateFlow<List<InboxNotification>>(emptyList())
    var inboxFailure: Throwable? = null
    val preferences = MutableStateFlow(NotificationPreferences())
    val subscriptions = MutableStateFlow<List<NotificationSubscription>>(emptyList())
    val readIds = mutableListOf<Long>()
    val deletedIds = mutableListOf<Long>()
    val snoozed = mutableListOf<Pair<Long, Long>>()
    val saved = mutableListOf<NotificationPreferences>()
    var markedAll = false
    var cleared = false

    override fun observeInbox(limit: Int): Flow<List<InboxNotification>> {
        val failure = inboxFailure
        return if (failure != null) flow { throw failure } else inbox
    }
    override fun observeUnreadCount(): Flow<Int> = inbox.map { rows -> rows.count { !it.isRead } }
    override fun observePreferences(): Flow<NotificationPreferences> = preferences
    override fun observeSubscriptions(): Flow<List<NotificationSubscription>> = subscriptions
    override fun observeSubscription(mediaId: Long, mediaType: String) = unused()
    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean) = unused()
    override suspend fun toggleSubscription(media: MediaSummary) = unused()
    override suspend fun updatePreferences(preferences: NotificationPreferences) {
        this.preferences.value = preferences.sanitized()
        saved += this.preferences.value
    }

    override suspend fun scan(force: Boolean) = unused()
    override suspend fun pendingForDelivery(since: Long) = unused()
    override suspend fun deliveredSince(since: Long) = unused()
    override suspend fun markDelivered(ids: List<Long>, at: Long) = unused()
    override suspend fun get(id: Long) = unused()
    override suspend fun markRead(id: Long) {
        readIds += id
    }

    override suspend fun markAllRead() {
        markedAll = true
    }

    override suspend fun snooze(id: Long, until: Long) {
        snoozed += id to until
    }

    override suspend fun delete(id: Long) {
        deletedIds += id
    }

    override suspend fun clearInbox() {
        cleared = true
    }

    override suspend fun createTestNotification() = unused()
    override suspend fun prune() = Unit
    override fun nowMillis(): Long = 0
}

private class FakeDetailsRepository : DetailsRepository {
    data class WatchedEpisode(
        val showId: Long,
        val season: Int,
        val episode: Int,
    )

    val episodes = mutableListOf<WatchedEpisode>()

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> =
        unused()

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? = unused()

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        force: Boolean,
    ): SeasonDetails = unused()
    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> = unused()
    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = unused()
    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = unused()
    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) = unused()
    override suspend fun setRating(media: MediaSummary, rating: Double?) = unused()

    override suspend fun setReview(media: MediaSummary, review: String?) = unused()
    override suspend fun rememberTitle(media: MediaSummary) = unused()
    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = unused()

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) {
        episodes += WatchedEpisode(showId, seasonNumber, episodeNumber)
    }

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = unused()

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = unused()
    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = unused()
    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = unused()

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) = Unit

    override suspend fun watchedEpisodeCount(showId: Long): Int = 0
}

private fun unused(): Nothing = error("not used by NotificationsViewModelTest")
