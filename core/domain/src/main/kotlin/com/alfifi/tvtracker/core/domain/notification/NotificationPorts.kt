package com.alfifi.tvtracker.core.domain.notification

import kotlinx.coroutines.flow.Flow

/** Copy from one event and the resources that are current *at render time*. */
data class NotificationCopy(val title: String, val body: String)

interface NotificationRenderer {
    /** One or more events of the same show/season: the plural Text is Trakt's range copy. */
    fun copy(events: List<NotificationEvent>): NotificationCopy

    fun channel(kind: NotificationKind): String
}

/**
 * A title the scan follows. There is no manual follow to store: the repository derives these
 * from the watch log — every watched title, and every series with a watched episode. Device
 * cursors deliberately live outside this value.
 */
data class FollowedTitle(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
    val primed: Boolean = false,
)

/** One event with this device's delivery state. Never carries inbox state: Trakt has none. */
data class PendingNotification(
    val event: NotificationEvent,
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    val androidId: Int? = null,
    val channel: String? = null,
)

interface NotificationFollowQueries {
    fun observePreferences(): Flow<NotificationPreferences>

    /**
     * The watched titles the scan checks, oldest change first by the watch stamp each row
     * carries. Derived, never written: marking or unmarking is the only subscription edit.
     */
    fun observeSubscriptions(): Flow<List<FollowedTitle>>

    suspend fun updatePreferences(preferences: NotificationPreferences)
}

interface NotificationDeliveryCommands {
    suspend fun pendingForDelivery(): List<PendingNotification>

    suspend fun claim(ids: List<Long>, at: Long): List<Long>

    suspend fun markDelivered(
        ids: List<Long>,
        androidId: Int?,
        channel: String,
        at: Long,
    )

    suspend fun markFailed(ids: List<Long>, at: Long, error: String) = Unit

    /** Withdraws one event for good (a failed test send must never deliver later). */
    suspend fun cancelEvent(id: Long) = Unit
}

/**
 * The one surface the UI, the workers and the details screen use. There is deliberately no way to
 * change read state from discovery or delivery code — and no read state at all.
 */
interface NotificationRepository :
    NotificationFollowQueries,
    NotificationDeliveryCommands {

    suspend fun scan(force: Boolean = false): NotificationScanSummary =
        NotificationScanSummary(0, 0, null)

    suspend fun reconcile() = Unit

    suspend fun createTestEvent(): NotificationEvent

    suspend fun cancelInvalidEvents() = Unit

    suspend fun prune(at: Long) = Unit

    fun nowMillis(): Long = System.currentTimeMillis()

    fun zone(): java.time.ZoneId = java.time.ZoneId.systemDefault()
}
