package com.alfifi.tvtracker.core.notifications

import android.content.Context
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The explicit test button posts through the real renderer, channel and link. It bypasses the
 * master switch because the user asked for it now, and it never touches a real release row.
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
        return postTest()
    }

    private suspend fun postTest(): TestNotificationResult {
        val event = repository.createTestEvent()
        val pending = repository.pendingForDelivery().firstOrNull { it.event.id == event.id }
        val posted = pending?.let { poster.publish(listOf(it)) }.orEmpty()
        val now = repository.nowMillis()
        posted.forEach { group ->
            repository.markDelivered(group.eventIds, group.androidId, group.channel, now)
        }
        if (posted.isEmpty()) {
            // Never leave the TEST row deliverable: the next delivery run would post a
            // ghost "test" notification long after the tap that asked for it.
            // The cleanup must finish even when the calling scope was cancelled mid-send:
            // swallowing that cancellation here left the TEST row deliverable — a ghost test
            // notification on the next delivery run. NonCancellable lets the single Room
            // update land; ensureActive then re-imposes the parent's cancellation instead
            // of returning Failed into a dead coroutine.
            withContext(NonCancellable) { runCatching { repository.cancelEvent(event.id) } }
            currentCoroutineContext().ensureActive()
            return TestNotificationResult.Failed
        }
        return TestNotificationResult.Posted
    }
}
