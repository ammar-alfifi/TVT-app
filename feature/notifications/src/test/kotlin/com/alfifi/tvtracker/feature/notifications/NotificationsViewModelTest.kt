package com.alfifi.tvtracker.feature.notifications

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationAction
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.core.domain.model.SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.model.availableActions
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val repository = FakeNotificationRepository()
    private val schedule = FakeNotificationSchedule()
    private val details = FakeDetailsRepository()

    private fun viewModel() = NotificationsViewModel(
        repository = repository,
        details = details,
        scheduler = schedule,
        clock = FIXED_CLOCK,
    )

    @Test
    fun `exposes the log with its unread count`() = runTest(testDispatcher) {
        repository.history.value = listOf(
            notification(id = 1, type = NotificationType.NEW_EPISODES, isRead = false),
            notification(id = 2, type = NotificationType.BACKLOG_REMINDER, isRead = true),
        )
        val viewModel = viewModel()
        observeState(viewModel)

        val state = viewModel.uiState.value

        assertThat(state.history).hasSize(2)
        assertThat(state.unreadCount).isEqualTo(1)
        assertThat(state.isEmpty).isFalse()
    }

    @Test
    fun `filtering narrows the log to a channel`() = runTest(testDispatcher) {
        repository.history.value = listOf(
            notification(id = 1, type = NotificationType.NEW_EPISODES),
            notification(id = 2, type = NotificationType.BACKLOG_REMINDER),
            notification(id = 3, type = NotificationType.NEW_SEASON),
        )
        val viewModel = viewModel()
        observeState(viewModel)

        viewModel.onFilterSelect(NotificationFilter.QUIET)

        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(2L)
    }

    @Test
    fun `per-tab unread counts are derived from the log`() = runTest(testDispatcher) {
        repository.history.value = listOf(
            notification(id = 1, type = NotificationType.NEW_EPISODES, isRead = false),
            notification(id = 2, type = NotificationType.NEW_SEASON, isRead = false),
            notification(id = 3, type = NotificationType.BACKLOG_REMINDER, isRead = true),
        )
        val viewModel = viewModel()
        observeState(viewModel)

        val state = viewModel.uiState.value

        assertThat(state.unreadOf(NotificationFilter.ALL)).isEqualTo(2)
        assertThat(state.unreadOf(NotificationFilter.EPISODES)).isEqualTo(2)
        assertThat(state.unreadOf(NotificationFilter.QUIET)).isEqualTo(0)
    }

    /** The UI state is `WhileSubscribed`, so a test must subscribe before reading `.value`. */
    private fun TestScope.observeState(viewModel: NotificationsViewModel) {
        backgroundScope.launch(testDispatcher) { viewModel.uiState.collect { } }
    }

    @Test
    fun `check now reports the posted count`() = runTest(testDispatcher) {
        schedule.result = 3
        val viewModel = viewModel()
        observeState(viewModel)

        viewModel.checkResults.test {
            viewModel.onCheckNow()
            assertThat(awaitItem()).isEqualTo(3)
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(schedule.runs).isEqualTo(1)
        assertThat(viewModel.uiState.value.checking).isFalse()
    }

    @Test
    fun `check now surfaces a failed run`() = runTest(testDispatcher) {
        schedule.result = NotificationSchedule.CHECK_FAILED
        val viewModel = viewModel()

        viewModel.checkResults.test {
            viewModel.onCheckNow()
            assertThat(awaitItem()).isEqualTo(NotificationSchedule.CHECK_FAILED)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `opening a notification marks it read`() = runTest(testDispatcher) {
        val unread = notification(id = 5, type = NotificationType.NEW_EPISODES, isRead = false)
        val viewModel = viewModel()

        viewModel.onOpen(unread)

        assertThat(repository.readIds).containsExactly(5L)
    }

    @Test
    fun `opening an already read notification writes nothing`() = runTest(testDispatcher) {
        val read = notification(id = 6, type = NotificationType.NEW_EPISODES, isRead = true)
        val viewModel = viewModel()

        viewModel.onOpen(read)

        assertThat(repository.readIds).isEmpty()
    }

    @Test
    fun `marking all, deleting and clearing delegate to the repository`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onClearUnread()
        viewModel.onDelete(9)
        viewModel.onClearHistory()

        assertThat(repository.markedAll).isTrue()
        assertThat(repository.deletedIds).containsExactly(9L)
        assertThat(repository.cleared).isTrue()
    }

    @Test
    fun `toggling a type writes the settings`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onToggleType(NotificationType.BACKLOG_REMINDER, enabled = false)

        assertThat(repository.saved.single().types[NotificationType.BACKLOG_REMINDER]).isFalse()
        assertThat(repository.saved.single().types[NotificationType.NEW_EPISODES]).isTrue()
    }

    @Test
    fun `the master switch is written through`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onEnableChange(false)

        assertThat(repository.saved.single().enabled).isFalse()
    }

    @Test
    fun `the interval is clamped to the allowed range`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onIntervalChange(99)

        assertThat(repository.saved.single().checkIntervalHours).isEqualTo(24)
    }

    @Test
    fun `settings list excludes the catch-all type`() {
        assertThat(SETTINGS_TYPES).doesNotContain(NotificationType.UNKNOWN)
        assertThat(SETTINGS_TYPES).hasSize(NotificationType.entries.size - 1)
    }

    @Test
    fun `mark watched writes the flag and marks the row read`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val item = notification(id = 3, type = NotificationType.NEW_EPISODES, isRead = false)

        viewModel.onAction(item, NotificationAction.MARK_WATCHED)

        assertThat(details.watched.map { it.first.mediaId }).containsExactly(3L)
        assertThat(details.watched.single().second).isTrue()
        assertThat(repository.readIds).containsExactly(3L)
    }

    @Test
    fun `remind later snoozes the row instead of writing state`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val item = notification(id = 4, type = NotificationType.BACKLOG_REMINDER, isRead = false)

        viewModel.onAction(item, NotificationAction.REMIND_LATER)

        assertThat(repository.snoozed.single().first).isEqualTo(4L)
        assertThat(repository.snoozed.single().second)
            .isEqualTo(SNOOZE_HOURS * 3_600_000L)
        assertThat(details.watched).isEmpty()
    }

    @Test
    fun `a row with no media offers no actions`() {
        val item = notification(id = 7, type = NotificationType.BADGE_LEVEL)

        assertThat(item.availableActions()).isEmpty()
    }

    @Test
    fun `episode rows offer watched and remind actions`() {
        val item = notification(id = 8, type = NotificationType.NEW_EPISODES)

        assertThat(item.availableActions())
            .containsExactly(NotificationAction.MARK_WATCHED, NotificationAction.REMIND_LATER)
            .inOrder()
    }
}

private class FakeNotificationSchedule : NotificationSchedule {

    var result = 0
    var runs = 0

    override fun schedulePeriodic(intervalHours: Int) = Unit

    override fun cancelPeriodic() = Unit

    override suspend fun runCheckNow(): Int {
        runs += 1
        return result
    }
}

private class FakeNotificationRepository : NotificationRepository {

    val history = MutableStateFlow<List<AppNotification>>(emptyList())
    val settings = MutableStateFlow(NotificationSettings())

    val readIds = mutableListOf<Long>()
    val deletedIds = mutableListOf<Long>()
    val snoozed = mutableListOf<Pair<Long, Long>>()
    val saved = mutableListOf<NotificationSettings>()
    var markedAll = false
    var cleared = false

    override fun observeHistory(limit: Int): Flow<List<AppNotification>> = history

    /** Derived from the log, exactly like the Room count query it stands in for. */
    override fun observeUnreadCount(): Flow<Int> = history.map { rows -> rows.count { !it.isRead } }

    override fun observeSettings(): Flow<NotificationSettings> = settings

    override fun observeSubscriptions(): Flow<List<NotificationSubscription>> = unusedNotifications()

    override fun observeSubscription(mediaId: Long, mediaType: String): Flow<NotificationSubscription?> =
        unusedNotifications()

    override suspend fun setSubscribed(
        media: MediaSummary,
        subscribed: Boolean,
        seasonCount: Int?,
    ): Boolean = unusedNotifications()

    override suspend fun toggleSubscription(media: MediaSummary, seasonCount: Int?): Boolean =
        unusedNotifications()

    override suspend fun updateSettings(settings: NotificationSettings) {
        this.settings.value = settings
        saved += settings
    }

    override suspend fun checkNow(force: Boolean): List<AppNotification> = unusedNotifications()

    override suspend fun markRead(id: Long) {
        readIds += id
    }

    override suspend fun snooze(id: Long, until: Long) {
        snoozed += id to until
    }

    override suspend fun markAllRead() {
        markedAll = true
    }

    override suspend fun delete(id: Long) {
        deletedIds += id
    }

    override suspend fun clearHistory() {
        cleared = true
    }

    override suspend fun pruneOlderThan(maxAgeDays: Int) = Unit
}

private fun notification(
    id: Long,
    type: NotificationType,
    isRead: Boolean = false,
) = AppNotification(
    id = id,
    dedupKey = "key-$id",
    type = type,
    title = "Title $id",
    body = "Body $id",
    mediaId = id,
    mediaType = "movie",
    posterPath = null,
    priority = NotificationPriority.NORMAL,
    receivedAt = 0L,
    isRead = isRead,
)

private fun unusedNotifications(): Nothing = error("not used by NotificationsViewModelTest")

private val FIXED_CLOCK: java.time.Clock =
    java.time.Clock.fixed(java.time.Instant.ofEpochMilli(0L), java.time.ZoneOffset.UTC)

/** Only [setWatched] is exercised by the row actions; everything else is unreachable here. */
private class FakeDetailsRepository : com.alfifi.tvtracker.core.domain.repository.DetailsRepository {

    val watched = mutableListOf<Pair<MediaSummary, Boolean>>()

    override suspend fun setWatched(media: MediaSummary, watched: Boolean) {
        this.watched += media to watched
    }

    override fun observeDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
    ): Flow<com.alfifi.tvtracker.core.domain.model.MediaDetails?> = unusedDetails()

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        language: String,
        force: Boolean,
    ): com.alfifi.tvtracker.core.domain.model.MediaDetails? = unusedDetails()

    override suspend fun season(
        mediaId: Long,
        seasonNumber: Int,
        language: String,
        force: Boolean,
    ): com.alfifi.tvtracker.core.domain.model.SeasonDetails = unusedDetails()

    override fun observeUserState(
        mediaId: Long,
        mediaType: String,
    ): Flow<com.alfifi.tvtracker.core.domain.model.UserMediaState?> = unusedDetails()

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = unusedDetails()

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = unusedDetails()

    override suspend fun setRating(media: MediaSummary, rating: Double?) = unusedDetails()

    override suspend fun setReview(media: MediaSummary, review: String?) = unusedDetails()

    override fun observeEpisodeStates(
        showId: Long,
    ): Flow<List<com.alfifi.tvtracker.core.domain.model.EpisodeWatchState>> = unusedDetails()

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
    ) = unusedDetails()

    override suspend fun setEpisodeRating(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
    ) = unusedDetails()

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = unusedDetails()

    override suspend fun setFavoritePerson(
        person: com.alfifi.tvtracker.core.domain.model.PersonSummary,
        favorite: Boolean,
    ) = unusedDetails()

    override suspend fun parentsGuide(
        imdbId: String,
    ): com.alfifi.tvtracker.core.domain.model.ParentsGuide? = unusedDetails()
}

private fun unusedDetails(): Nothing = error("not used by NotificationsViewModelTest")
