package com.alfifi.tvtracker.core.notifications

import android.content.Context
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** "Send a test notification" from the settings screen. */
@Singleton
class NotificationTester @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NotificationRepository,
    private val poster: NotificationPoster,
) : NotificationTestSender {

    override suspend fun send(): TestNotificationResult {
        NotificationChannels.ensure(context)
        return if (!poster.canPost()) {
            TestNotificationResult.NotAllowed
        } else {
            val item = repository.createTestNotification()
            val posted = poster.publish(listOf(item))
            if (posted.isEmpty()) {
                TestNotificationResult.Failed
            } else {
                repository.markDelivered(posted, repository.nowMillis())
                TestNotificationResult.Posted
            }
        }
    }
}
