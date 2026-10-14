package com.alfifi.tvtracker.feature.notifications

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.NotificationType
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

    private fun viewModel() = NotificationsViewModel(repository = repository, scheduler = schedule)

    @Test
    fun `exposes the log with its unread count`() = runTest(testDispatcher) {
        repository.history.value = listOf(
            notification(id = 1, type = NotificationType.NEW_EPISODES, isRead = false),
            notification(id = 2, type = NotificationType.TRENDING, isRead = true),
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
            notification(id = 2, type = NotificationType.TRENDING),
            notification(id = 3, type = NotificationType.RECOMMENDATION),
        )
        val viewModel = viewModel()
        observeState(viewModel)

        viewModel.onFilterSelect(NotificationFilter.TRENDING)

        assertThat(viewModel.uiState.value.visible.map { it.id }).containsExactly(2L)
    }

    @Test
    fun `per-tab unread counts are derived from the log`() = runTest(testDispatcher) {
        repository.history.value = listOf(
            notification(id = 1, type = NotificationType.NEW_EPISODES, isRead = false),
            notification(id = 2, type = NotificationType.NEW_SEASON, isRead = false),
            notification(id = 3, type = NotificationType.TRENDING, isRead = true),
        )
        val viewModel = viewModel()
        observeState(viewModel)

        val state = viewModel.uiState.value

        assertThat(state.unreadOf(NotificationFilter.ALL)).isEqualTo(2)
        assertThat(state.unreadOf(NotificationFilter.EPISODES)).isEqualTo(2)
        assertThat(state.unreadOf(NotificationFilter.TRENDING)).isEqualTo(0)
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

        viewModel.onToggleType(NotificationType.TRENDING, enabled = false)

        assertThat(repository.saved.single().types[NotificationType.TRENDING]).isFalse()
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
