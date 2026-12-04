package com.alfifi.tvtracker.core.notifications

import android.content.Context
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The explicit test button posts through the real renderer, channel and link. It bypasses quiet
 * hours and the daily cap because the user asked for it now, and it never counts towards the cap.
 */
@Singleton
class NotificationTester @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NotificationRepository,
    private val poster: NotificationPoster,
) : NotificationTestSender {

    override suspend fun send(): TestNotificationResult {
        NotificationChannels.ensure(context)
        if (!poster.canPost()) return TestNotificationResult.NotAllowed
        val event = repository.createTestEvent()
        val item = repository.get(event.id)
        val posted = if (item == null) emptyList() else poster.publish(listOf(item))
        return when {
            posted.isEmpty() -> TestNotificationResult.Failed
            else -> {
                repository.markDelivered(posted, repository.nowMillis())
                TestNotificationResult.Posted
            }
        }
    }
}
