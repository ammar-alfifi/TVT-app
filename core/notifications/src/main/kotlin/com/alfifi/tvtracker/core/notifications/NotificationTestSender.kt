package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult

/** The test-notification command, behind an interface for the screen's tests. */
interface NotificationTestSender {
    suspend fun send(): TestNotificationResult
}
