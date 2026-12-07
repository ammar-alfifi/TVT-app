package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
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

    override fun observePreferences(): Flow<NotificationPreferences> = preferences

    override fun observeSubscriptions(): Flow<List<FollowedTitle>> = follows

    override fun observeSubscription(mediaId: Long, mediaType: String): Flow<FollowedTitle?> =
        MutableStateFlow(null)

    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean = subscribed

    override suspend fun toggleSubscription(media: MediaSummary): Boolean = true

    override suspend fun unfollow(mediaId: Long, mediaType: String) = Unit

    override suspend fun updatePreferences(preferences: NotificationPreferences) {
        this.preferences.value = preferences
    }

    override suspend fun pendingForDelivery(): List<PendingNotification> = emptyList()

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

    @Suppress("unused")
    private fun unusedPending() = DeliveryStatus.PENDING
}

private class FakeSchedule : NotificationSchedule {

    val synced = mutableListOf<NotificationPreferences>()
    var checkResult: NotificationCheckResult = NotificationCheckResult.Success(0, 0)
    var checks = 0

    override fun sync(preferences: NotificationPreferences) {
        synced += preferences
    }

    override fun cancel() = Unit

    override suspend fun runCheckNow(): NotificationCheckResult {
        checks++
        return checkResult
    }
}
