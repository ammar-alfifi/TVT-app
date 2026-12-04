package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.MediaSummary
import kotlinx.coroutines.flow.Flow

/** Copy from one event and the resources that are current *at render time*. */
data class NotificationCopy(val title: String, val body: String)

interface NotificationRenderer {
    fun copy(event: NotificationEvent): NotificationCopy

    fun channel(kind: NotificationKind): String
}

/** A title the user follows. Device cursors deliberately live outside this value. */
data class FollowedTitle(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
    val notifyEpisodes: Boolean = true,
    val notifyPremieres: Boolean = true,
    val notifyUpcoming: Boolean = true,
    val primed: Boolean = false,
    val lastSeenSeason: Int? = null,
    val lastSeenEpisode: Int? = null,
    val nextAirAt: Long? = null,
) {
    val muted: Boolean get() = !notifyEpisodes && !notifyPremieres && !notifyUpcoming
}

/** Reading, snoozing and deleting are not delivery state. */
data class InboxState(
    val eventId: Long,
    val readAt: Long? = null,
    val snoozedUntil: Long? = null,
    val deletedAt: Long? = null,
)

/** One device's attempt ledger, claiming publication atomically. */
data class DeliveryState(
    val eventId: Long,
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    val androidId: Int? = null,
    val channel: String? = null,
    val postedAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val error: String? = null,
)

interface NotificationInboxQueries {
    fun observeInbox(now: Long, limit: Int): Flow<List<InboxNotification>>

    fun observeUnreadCount(now: Long): Flow<Int>

    fun observeUnreadCounts(now: Long): Flow<NotificationUnreadCounts>

    fun searchInbox(pattern: String, now: Long, limit: Int): Flow<List<InboxNotification>>

    suspend fun get(id: Long): InboxNotification?
}

interface NotificationFollowQueries {
    fun observePreferences(): Flow<NotificationPreferences>

    fun observeSubscriptions(): Flow<List<FollowedTitle>>

    fun observeSubscription(mediaId: Long, mediaType: String): Flow<FollowedTitle?>

    suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean

    suspend fun toggleSubscription(media: MediaSummary): Boolean

    suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean)

    suspend fun unfollow(mediaId: Long, mediaType: String)

    suspend fun updatePreferences(preferences: NotificationPreferences)
}

interface NotificationDeliveryCommands {
    suspend fun pendingForDelivery(): List<InboxNotification>

    suspend fun deliveredSince(since: Long): Int

    suspend fun claim(ids: List<Long>, at: Long): List<Long> = emptyList()

    suspend fun markDelivered(ids: List<Long>, at: Long)

    suspend fun markFailed(ids: List<Long>, at: Long, error: String) = Unit

    suspend fun markDismissed(id: Long) = Unit

    suspend fun markSystemPosted(id: Long, androidId: Int, channel: String, at: Long) = Unit
}

/**
 * The one surface the UI, the workers and the details screen use. It deliberately offers no way to
 * change read state from discovery or delivery code.
 */
@Suppress("TooManyFunctions") // four cohesive read/write faces in one injected seam.
interface NotificationRepository :
    NotificationInboxQueries,
    NotificationFollowQueries,
    NotificationDeliveryCommands {

    suspend fun scan(force: Boolean = false): NotificationScanSummary =
        NotificationScanSummary(0, 0, null)

    suspend fun processOutbox(): Int = 0

    suspend fun reconcile() = Unit

    suspend fun createTestEvent(): InboxNotification

    suspend fun markRead(id: Long)

    suspend fun markUnread(id: Long)

    suspend fun markAllRead()

    suspend fun snooze(id: Long, until: Long)

    /** Logical delete: the row can still be restored until the undo window ends. */
    suspend fun softDelete(id: Long)

    suspend fun softDeleteAll()

    suspend fun restore(id: Long) = Unit

    suspend fun restoreAll() = Unit

    suspend fun prune(at: Long) = Unit

    suspend fun cancelInvalidEvents() = Unit

    fun nowMillis(): Long = System.currentTimeMillis()

    fun zone(): java.time.ZoneId = java.time.ZoneId.systemDefault()
}
