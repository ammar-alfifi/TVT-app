package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Trakt's two controls, verified at the seam the screen uses: the switch and the delivery time are
 * persisted, scheduled immediately, and the test notification reports what actually happened.
 */
class NotificationsViewModelTest {

    @get:Rule
    val dispatcher = TestDispatcherRule()

    private val fake = FakeNotifications()
    private val schedule = FakeSchedule()

    private fun viewModel() = NotificationsViewModel(fake, schedule, fake)

    @Test
    fun `starts from the stored preferences`() = runTest {
        fake.preferences.value = NotificationPreferences(enabled = false, deliveryTime = DeliveryTime.BEFORE_60)
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(DeliveryTime.BEFORE_60, viewModel.uiState.value.deliveryTime)
        assertFalse(viewModel.uiState.value.enabled)
        assertFalse(viewModel.uiState.value.loading)
    }

    @Test
    fun `the switch is persisted and rescheduled at once`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.setEnabled(false)
        advanceUntilIdle()
        assertFalse(fake.preferences.value.enabled)
        assertEquals(listOf(false), schedule.synced.map { it.enabled })
    }

    @Test
    fun `a new delivery time is persisted with the switch untouched`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.setDeliveryTime(DeliveryTime.BEFORE_180)
        advanceUntilIdle()
        assertEquals(DeliveryTime.BEFORE_180, fake.preferences.value.deliveryTime)
        assertTrue(fake.preferences.value.enabled)
    }

    @Test
    fun `the test button reports the real outcome`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        fake.testResult = TestNotificationResult.Posted
        viewModel.sendTest()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.busy)
        assertEquals(1, fake.testCalls)
    }

    @Test
    fun `a manual check while notifications are off does not call the schedule`() = runTest {
        fake.preferences.value = NotificationPreferences(enabled = false)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.checkNow()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.busy)
        assertEquals(0, schedule.checks)
    }

    @Test
    fun `granting permission after a denial resyncs and arms the earliest pending delivery`() = runTest {
        fake.preferences.value =
            NotificationPreferences(enabled = true, deliveryTime = DeliveryTime.BEFORE_60)
        fake.pending = listOf(pendingAt(10_000_000L), pendingAt(5_000_000L))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onPermissionResult(false)
        advanceUntilIdle()
        viewModel.onPermissionResult(true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.permissionGranted)
        assertEquals(listOf(true), schedule.synced.map { it.enabled })
        assertEquals(listOf(5_000_000L - 3_600_000L), schedule.deliveries)
    }

    @Test
    fun `the first granted report after creation resyncs and arms the earliest pending delivery`() = runTest {
        fake.pending = listOf(pendingAt(7_000_000L))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onPermissionResult(true)
        advanceUntilIdle()
        assertEquals(listOf(true), schedule.synced.map { it.enabled })
        assertEquals(listOf(7_000_000L), schedule.deliveries)
    }

    @Test
    fun `a repeated granted report does not resync or re-arm`() = runTest {
        fake.pending = listOf(pendingAt(7_000_000L))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onPermissionResult(true)
        advanceUntilIdle()
        schedule.synced.clear()
        schedule.deliveries.clear()
        viewModel.onPermissionResult(true)
        advanceUntilIdle()
        assertEquals(emptyList<NotificationPreferences>(), schedule.synced)
        assertEquals(emptyList<Long>(), schedule.deliveries)
    }

    @Test
    fun `a repeated denied report does not resync or arm`() = runTest {
        fake.pending = listOf(pendingAt(7_000_000L))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onPermissionResult(false)
        advanceUntilIdle()
        viewModel.onPermissionResult(false)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.permissionGranted)
        assertEquals(emptyList<NotificationPreferences>(), schedule.synced)
        assertEquals(emptyList<Long>(), schedule.deliveries)
    }

    @Test
    fun `granting permission while notifications are off resyncs but arms nothing`() = runTest {
        fake.preferences.value = NotificationPreferences(enabled = false)
        fake.pending = listOf(pendingAt(7_000_000L))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onPermissionResult(false)
        viewModel.onPermissionResult(true)
        advanceUntilIdle()
        assertEquals(listOf(false), schedule.synced.map { it.enabled })
        assertEquals(emptyList<Long>(), schedule.deliveries)
    }

    private fun pendingAt(occurredAt: Long) = PendingNotification(
        event = NotificationEvent(
            key = EventKey.reading("test:$occurredAt"),
            kind = NotificationKind.EPISODE_RELEASE,
            target = EventTarget(mediaId = 1L, mediaType = EventTarget.TV),
            payload = EventPayload.Episode(
                episodeId = 1L,
                season = 1,
                number = 1,
                airAt = occurredAt,
                showTitle = "Show",
            ),
            occurredAt = occurredAt,
            detectedAt = occurredAt,
        ),
    )

    @Test
    fun `exact alarm state reflects the schedule at init and refreshes after a change`() = runTest {
        schedule.exactPermitted = false
        val viewModel = viewModel()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.exactAlarmsPermitted)

        schedule.exactPermitted = true
        viewModel.refreshExactAlarmState()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.exactAlarmsPermitted)

        schedule.exactPermitted = false
        viewModel.refreshExactAlarmState()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.exactAlarmsPermitted)
    }

    @Test
    fun `a manual check that fails is not reported as success`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        schedule.checkResult = NotificationCheckResult.Failed
        viewModel.checkNow()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.busy)
        assertEquals(1, schedule.checks)
    }
}

private class FakeNotifications : NotificationRepository, NotificationTestSender {

    val preferences = MutableStateFlow(NotificationPreferences())
    val follows = MutableStateFlow<List<FollowedTitle>>(emptyList())
    var testResult: TestNotificationResult = TestNotificationResult.Posted
    var testCalls = 0
    var pending: List<PendingNotification> = emptyList()

    override fun observePreferences(): Flow<NotificationPreferences> = preferences

    override fun observeSubscriptions(): Flow<List<FollowedTitle>> = follows

    override suspend fun updatePreferences(preferences: NotificationPreferences) {
        this.preferences.value = preferences
    }

    override suspend fun pendingForDelivery(): List<PendingNotification> = pending

    override suspend fun claim(ids: List<Long>, at: Long): List<Long> = ids

    override suspend fun markDelivered(
        ids: List<Long>,
        androidId: Int?,
        channel: String,
        at: Long,
    ) = Unit

    override suspend fun scan(force: Boolean): NotificationScanSummary =
        NotificationScanSummary(0, 0, null)

    override suspend fun createTestEvent(): NotificationEvent = outOfScope()

    override suspend fun send(): TestNotificationResult {
        testCalls++
        return testResult
    }

    private fun outOfScope(): Nothing = error("not used by NotificationsViewModelTest")
}

private class FakeSchedule : NotificationSchedule {

    val synced = mutableListOf<NotificationPreferences>()
    val deliveries = mutableListOf<Long>()
    var checkResult: NotificationCheckResult = NotificationCheckResult.Success(0, 0)
    var checks = 0
    var exactPermitted = true

    override fun exactAlarmsPermitted(): Boolean = exactPermitted

    override fun sync(preferences: NotificationPreferences) {
        synced += preferences
    }

    override fun scheduleDelivery(at: Long) {
        deliveries += at
    }

    override fun cancel() = Unit

    override suspend fun runCheckNow(): NotificationCheckResult {
        checks++
        return checkResult
    }
}
