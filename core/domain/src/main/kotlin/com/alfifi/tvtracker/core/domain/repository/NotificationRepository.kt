package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import kotlinx.coroutines.flow.Flow

/**
 * The notification centre surface: inbox, subscription ledger, preferences and the two commands
 * that generate and deliver notifications.
 *
 * Delivery is deliberately split from generation: [scan] persists everything it discovers, and
 * [pendingForDelivery]/[markDelivered] let the worker apply quiet hours and the daily cap without
 * losing a row that had to wait.
 */
@Suppress("TooManyFunctions") // one cohesive read/write surface for the centre.
interface NotificationRepository {

    /** Newest first; snoozed rows are hidden until their snooze expires. */
    fun observeInbox(limit: Int = DEFAULT_INBOX_LIMIT): Flow<List<InboxNotification>>

    fun observeUnreadCount(): Flow<Int>

    fun observePreferences(): Flow<NotificationPreferences>

    fun observeSubscriptions(): Flow<List<NotificationSubscription>>

    fun observeSubscription(mediaId: Long, mediaType: String): Flow<NotificationSubscription?>

    suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean

    suspend fun toggleSubscription(media: MediaSummary): Boolean

    suspend fun updatePreferences(preferences: NotificationPreferences)

    /** Runs every source once, stores the new rows and returns what was found. */
    suspend fun scan(force: Boolean = false): NotificationScanSummary

    /** Undelivered rows from the recent past, including rows held back by quiet hours/cap. */
    suspend fun pendingForDelivery(since: Long = nowMillis() - PENDING_WINDOW_MILLIS): List<InboxNotification>

    suspend fun deliveredSince(since: Long): Int

    suspend fun markDelivered(ids: List<Long>, at: Long = nowMillis())

    suspend fun get(id: Long): InboxNotification?

    suspend fun markRead(id: Long)

    suspend fun markAllRead()

    suspend fun snooze(id: Long, until: Long)

    suspend fun delete(id: Long)

    suspend fun clearInbox()

    /** Creates a test row and returns it, so the settings screen can post one real notification. */
    suspend fun createTestNotification(): InboxNotification

    suspend fun prune()

    fun nowMillis(): Long

    companion object {
        const val DEFAULT_INBOX_LIMIT = 300
        const val PENDING_WINDOW_MILLIS = 48 * 60 * 60 * 1000L
    }
}
