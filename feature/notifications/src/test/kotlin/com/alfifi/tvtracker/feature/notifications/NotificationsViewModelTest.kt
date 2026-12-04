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
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
        repository.counts.value = NotificationUnreadCounts(mapOf(NotificationCategory.EPISODES to 1))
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
    fun `filter counts come from the repository, not from the loaded window`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false),
            item(2, Kind.NEW_EPISODE, read = true),
            item(3, Kind.BACKLOG, read = false),
        )
        repository.counts.value = NotificationUnreadCounts(
            mapOf(NotificationCategory.EPISODES to 7, NotificationCategory.REMINDERS to 2),
        )
        val viewModel = viewModel()
        observe(viewModel)

        assertThat(viewModel.uiState.value.unreadCount).isEqualTo(9)
        assertThat(viewModel.uiState.value.unreadOf(NotificationFilter.EPISODES)).isEqualTo(7)
        assertThat(viewModel.uiState.value.unreadOf(NotificationFilter.REMINDERS)).isEqualTo(2)
        assertThat(viewModel.uiState.value.unreadOf(NotificationFilter.ALL)).isEqualTo(9)

        viewModel.onFilterSelect(NotificationFilter.EPISODES)
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L, 2L)
    }

    @Test
    fun `search debounces before querying the repository`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false, title = "alpha show"),
            item(2, Kind.NEW_EPISODE, read = false, title = "beta show"),
        )
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onSearchQueryChange("alpha")
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS - 1)
        runCurrent()

        assertThat(repository.searched).isEmpty()
        assertThat(viewModel.uiState.value.visible).hasSize(2)

        advanceTimeBy(1)
        runCurrent()

        assertThat(repository.searched.map { it.first }).containsExactly("alpha")
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L)
        assertThat(viewModel.uiState.value.searchQuery).isEqualTo("alpha")
    }

    @Test
    fun `clearing the search restores the full feed`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false, title = "alpha show"),
            item(2, Kind.NEW_EPISODE, read = false, title = "beta show"),
        )
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onSearchQueryChange("alpha")
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L)

        viewModel.onClearSearch()

        assertThat(viewModel.uiState.value.searchQuery).isEmpty()
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L, 2L)
    }

    @Test
    fun `paging grows the window to the repository cap and stops`() = runTest(testDispatcher) {
        repository.inbox.value = (1L..400L).map { id -> item(id, Kind.NEW_EPISODE, read = false) }
        val viewModel = viewModel()
        observe(viewModel)

        assertThat(viewModel.uiState.value.items).hasSize(FEED_PAGE_SIZE)

        repeat(10) { viewModel.onLoadMore() }

        // The window is a scrolling device, not a silent 300-row ceiling: all 400 rows are
        // reachable, and once they are loaded there is nothing more to request.
        assertThat(viewModel.uiState.value.windowSize).isEqualTo(440)
        assertThat(viewModel.uiState.value.items).hasSize(400)

        viewModel.onLoadMore()

        assertThat(viewModel.uiState.value.windowSize).isEqualTo(440)
    }

    @Test
    fun `a sparse filter extends the window until a screenful is visible`() = runTest(testDispatcher) {
        val people = (1L..60L).map { id -> item(id, Kind.FAVORITE_WORK, read = false) }
        val episodes = (61L..120L).map { id -> item(id, Kind.NEW_EPISODE, read = false) }
        repository.inbox.value = people + episodes
        val viewModel = viewModel()
        observe(viewModel)

        assertThat(viewModel.uiState.value.windowSize).isEqualTo(FEED_PAGE_SIZE)

        viewModel.onFilterSelect(NotificationFilter.EPISODES)
        runCurrent()

        assertThat(viewModel.uiState.value.windowSize).isEqualTo(FEED_PAGE_SIZE * 2)
        assertThat(viewModel.uiState.value.visible).hasSize(20)
    }

    @Test
    fun `toggle read calls markUnread for a read row and markRead for an unread row`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()

            viewModel.onToggleRead(item(7, Kind.NEW_EPISODE, read = true))
            viewModel.onToggleRead(item(8, Kind.NEW_EPISODE, read = false))

            assertThat(repository.markUnreadIds).containsExactly(7L)
            assertThat(repository.readIds).containsExactly(8L)
        }

    @Test
    fun `delete hides the row immediately and commits only after the undo window`() =
        runTest(testDispatcher) {
            repository.inbox.value = listOf(
                item(1, Kind.NEW_EPISODE, read = false),
                item(2, Kind.NEW_EPISODE, read = false),
            )
            val viewModel = viewModel()
            observe(viewModel)

            viewModel.onDelete(1)

            assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(2L)
            assertThat(repository.deletedIds).isEmpty()

            advanceTimeBy(UNDO_WINDOW_MILLIS - 1)
            runCurrent()
            assertThat(repository.deletedIds).isEmpty()

            advanceTimeBy(1)
            runCurrent()
            assertThat(repository.deletedIds).containsExactly(1L)
            assertThat(viewModel.uiState.value.pendingDeletes).isEmpty()
        }

    @Test
    fun `undoing a delete cancels the pending repository write`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(
            item(1, Kind.NEW_EPISODE, read = false),
            item(2, Kind.NEW_EPISODE, read = false),
        )
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onDelete(1)
        viewModel.onUndoDelete(1)
        advanceTimeBy(UNDO_WINDOW_MILLIS)
        runCurrent()

        assertThat(repository.deletedIds).isEmpty()
        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L, 2L)
    }

    @Test
    fun `repeated delete of one row keeps a single write that undo can cancel`() =
        runTest(testDispatcher) {
            repository.inbox.value = listOf(
                item(1, Kind.NEW_EPISODE, read = false),
                item(2, Kind.NEW_EPISODE, read = false),
            )
            val viewModel = viewModel()
            observe(viewModel)

            // Material3's SwipeToDismissBox can resolve one gesture more than once; every repeat
            // used to queue another delete job, so undo cancelled only the last one and the row
            // still disappeared when the undo window closed.
            viewModel.events.test {
                viewModel.onDelete(1)
                viewModel.onDelete(1)
                viewModel.onDelete(1)
                assertThat(awaitItem()).isEqualTo(NotificationsEvent.DeletePending(1))
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.onUndoDelete(1)
            advanceTimeBy(UNDO_WINDOW_MILLIS)
            runCurrent()

            assertThat(repository.deletedIds).isEmpty()
            assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(1L, 2L)
        }

    @Test
    fun `clearing the history waits for the undo window before writing`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(item(1, Kind.NEW_EPISODE, read = false))
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onClearInbox()

        assertThat(viewModel.uiState.value.visible).isEmpty()
        assertThat(repository.cleared).isFalse()

        advanceTimeBy(UNDO_WINDOW_MILLIS)
        runCurrent()

        assertThat(repository.cleared).isTrue()
        assertThat(viewModel.uiState.value.pendingClear).isFalse()
    }

    @Test
    fun `undoing a clear restores the feed without writing`() = runTest(testDispatcher) {
        repository.inbox.value = listOf(item(1, Kind.NEW_EPISODE, read = false))
        val viewModel = viewModel()
        observe(viewModel)

        viewModel.onClearInbox()
        viewModel.onUndoClear()
        advanceTimeBy(UNDO_WINDOW_MILLIS)
        runCurrent()

        assertThat(repository.cleared).isFalse()
        assertThat(viewModel.uiState.value.visible).hasSize(1)
    }

    @Test
    fun `check now emits the result and clears the busy flag`() = runTest(testDispatcher) {
        schedule.result = NotificationCheckResult.Success(posted = 2, discovered = 3, failed = 0)
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.onCheckNow()
            assertThat(awaitItem()).isEqualTo(
                NotificationsEvent.CheckFinished(NotificationCheckResult.Success(2, 3, 0)),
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
        assertThat(tray.cancelled).containsExactly(7)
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
    fun `mark all read delegates to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onClearUnread()

        assertThat(repository.markedAll).isTrue()
    }

    @Test
    fun `settings changes are written through`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onEnabledChange(false)
        viewModel.onToggleKind(Kind.BACKLOG, false)
        viewModel.onDailyLimitChange(3)
        viewModel.onScanIntervalChange(99)
        viewModel.onQuietStartMinute(21 * 60 + 30)
        viewModel.onQuietEndMinute(7 * 60 + 15)

        val saved = repository.saved.last()
        assertThat(saved.enabled).isFalse()
        assertThat(saved.kinds[Kind.BACKLOG]).isFalse()
        assertThat(saved.dailyLimit).isEqualTo(3)
        assertThat(saved.scanIntervalHours).isEqualTo(24)
        assertThat(saved.quietHours.startMinute).isEqualTo(21 * 60 + 30)
        assertThat(saved.quietHours.endMinute).isEqualTo(7 * 60 + 15)
    }

    @Test
    fun `muting a followed work silences its alerts`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onSubscriptionMute(subscription(), muted = true)

        assertThat(repository.subscriptionWrites)
            .containsExactly(Triple(21L, "tv", false))
    }

    @Test
    fun `unmuting a followed work restores its alerts`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onSubscriptionMute(subscription(), muted = false)

        assertThat(repository.subscriptionWrites)
            .containsExactly(Triple(21L, "tv", true))
    }

    @Test
    fun `unfollow removes the followed work`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onUnfollow(subscription())

        assertThat(repository.unfollowed).containsExactly(21L to "tv")
    }

    @Test
    fun `undoing an unfollow re-subscribes the same work`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onRestoreSubscription(subscription())

        val restored = repository.subscribed.single()
        assertThat(restored.mediaId).isEqualTo(21L)
        assertThat(restored.mediaType).isEqualTo("tv")
        assertThat(restored.title).isEqualTo("followed title")
        assertThat(restored.posterPath).isEqualTo("/poster.jpg")
    }

    private fun TestScope.observe(viewModel: NotificationsViewModel) {
        backgroundScope.launch(testDispatcher) { viewModel.uiState.collect { } }
    }

    private fun subscription(): FollowedTitle = FollowedTitle(
        mediaId = 21,
        mediaType = "tv",
        title = "followed title",
        posterPath = "/poster.jpg",
        createdAt = 0,
        nextAirAt = 1_700_000_000_000,
    )

    private fun item(
        id: Long,
        kind: Kind,
        read: Boolean,
        title: String = "title",
        body: String = "body",
    ): InboxNotification = InboxNotification(
        id = id,
        eventKey = "event_$id",
        kind = kind,
        title = title,
        body = body,
        mediaId = 11,
        mediaType = "tv",
        posterPath = null,
        priority = NotificationPriority.NORMAL,
        occurredAt = 0,
        readAt = if (read) 1L else null,
        snoozedUntil = null,
        deliveredAt = null,
        episode = EpisodeRef(id = 300, title = "ep", season = 2, number = 5, seasonTotal = 8),
        androidId = id.toInt(),
    )
}

private class FakeSchedule : NotificationSchedule {
    var result: NotificationCheckResult = NotificationCheckResult.Success(0, 0, 0)
    var runs = 0

    override fun sync(
        preferences: NotificationPreferences,
        subscriptions: List<FollowedTitle>,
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
    val cancelled = mutableListOf<Int?>()
    var cancelledAll = false

    override fun cancel(androidId: Int?) {
        cancelled += androidId
    }

    override fun cancelAll() {
        cancelledAll = true
    }
}

private class FakeNotificationRepository : NotificationRepository {
    val inbox = MutableStateFlow<List<InboxNotification>>(emptyList())
    val counts = MutableStateFlow(NotificationUnreadCounts.EMPTY)
    var inboxFailure: Throwable? = null
    val preferences = MutableStateFlow(NotificationPreferences())
    val subscriptions = MutableStateFlow<List<FollowedTitle>>(emptyList())
    val readIds = mutableListOf<Long>()
    val markUnreadIds = mutableListOf<Long>()
    val deletedIds = mutableListOf<Long>()
    val snoozed = mutableListOf<Pair<Long, Long>>()
    val saved = mutableListOf<NotificationPreferences>()
    val subscriptionWrites = mutableListOf<Triple<Long, String, Boolean>>()
    val unfollowed = mutableListOf<Pair<Long, String>>()
    val subscribed = mutableListOf<MediaSummary>()
    val searched = mutableListOf<Pair<String, Int>>()
    var markedAll = false
    var cleared = false

    override fun observeInbox(now: Long, limit: Int): Flow<List<InboxNotification>> {
        val failure = inboxFailure
        return if (failure != null) {
            flow { throw failure }
        } else {
            inbox.map { rows -> rows.take(limit) }
        }
    }

    override fun observeUnreadCount(now: Long): Flow<Int> = inbox.map { rows -> rows.count { !it.isRead } }
    override fun observeUnreadCounts(now: Long): Flow<NotificationUnreadCounts> = counts

    override fun searchInbox(pattern: String, now: Long, limit: Int): Flow<List<InboxNotification>> {
        searched += pattern to limit
        return inbox.map { rows ->
            rows.filter { row ->
                row.title.contains(pattern, ignoreCase = true) || row.body.contains(pattern, ignoreCase = true)
            }.take(limit)
        }
    }

    override fun observePreferences(): Flow<NotificationPreferences> = preferences
    override fun observeSubscriptions(): Flow<List<FollowedTitle>> = subscriptions
    override fun observeSubscription(mediaId: Long, mediaType: String) = unused()
    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean {
        this.subscribed += media
        return subscribed
    }

    override suspend fun toggleSubscription(media: MediaSummary) = unused()
    override suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean) {
        subscriptionWrites += Triple(mediaId, mediaType, enabled)
    }

    override suspend fun unfollow(mediaId: Long, mediaType: String) {
        unfollowed += mediaId to mediaType
    }

    override suspend fun updatePreferences(preferences: NotificationPreferences) {
        this.preferences.value = preferences.sanitized()
        saved += this.preferences.value
    }

    override suspend fun scan(force: Boolean) = unused()
    override suspend fun pendingForDelivery() = unused()
    override suspend fun deliveredSince(since: Long) = unused()
    override suspend fun markDelivered(ids: List<Long>, at: Long) = unused()
    override suspend fun get(id: Long) = inbox.value.firstOrNull { it.id == id }

    override suspend fun markRead(id: Long) {
        readIds += id
        inbox.value = inbox.value.map { row -> if (row.id == id) row.copy(readAt = 1L) else row }
    }

    override suspend fun markUnread(id: Long) {
        markUnreadIds += id
        inbox.value = inbox.value.map { row -> if (row.id == id) row.copy(readAt = null) else row }
    }

    override suspend fun markAllRead() {
        markedAll = true
    }

    override suspend fun snooze(id: Long, until: Long) {
        snoozed += id to until
    }

    override suspend fun softDelete(id: Long) {
        deletedIds += id
        inbox.value = inbox.value.filterNot { row -> row.id == id }
    }

    override suspend fun softDeleteAll() {
        cleared = true
        inbox.value = emptyList()
    }

    override suspend fun createTestEvent() = unused()
    override suspend fun prune(at: Long) = Unit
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
