package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.NotificationEventRow
import com.alfifi.tvtracker.core.database.dao.NotificationStoreDao
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity

/**
 * In-memory [NotificationStoreDao] whose answers mirror the SQL in the real DAO statement by
 * statement: insert-or-ignore on the unique event key, the pending join (ACTIVE events with a
 * PENDING/FAILED delivery, oldest first), the lease-guarded claim, the allocate-only-once
 * Android id, and the grouped-post sibling that never receives an id of its own. Tests pin
 * `NotificationStore` against this contract; Room itself still needs an instrumented test.
 */
class FakeNotificationStoreDao : NotificationStoreDao {

    private val events = linkedMapOf<Long, NotificationEventEntity>()
    private val deliveries = linkedMapOf<Long, NotificationDeliveryEntity>()
    private var nextId = 1L

    /** Media the user still follows, for the unfollowed-cancellation pass. */
    val followed = mutableSetOf<Pair<Long, String>>()

    var claimCalls = 0
    var assignAttempts = 0
    var updateEventCalls = 0

    fun deliveryOf(eventId: Long): NotificationDeliveryEntity? = deliveries[eventId]

    fun eventCount(): Int = events.size

    override suspend fun pending(): List<NotificationEventRow> =
        events.values
            .filter { it.status == "ACTIVE" }
            .mapNotNull { event ->
                val delivery = deliveries[event.id] ?: return@mapNotNull null
                if (delivery.status !in setOf("PENDING", "FAILED")) return@mapNotNull null
                NotificationEventRow(
                    eventId = event.id,
                    eventKey = event.eventKey,
                    kind = event.kind,
                    mediaId = event.mediaId,
                    mediaType = event.mediaType,
                    payload = event.payload,
                    occurredAt = event.occurredAt,
                    detectedAt = event.detectedAt,
                    status = event.status,
                    deliveryStatus = delivery.status,
                    androidId = delivery.androidId,
                    channel = delivery.channel,
                )
            }
            .sortedWith(compareBy({ it.occurredAt }, { it.eventId }))

    override suspend fun postedSince(since: Long): Int =
        deliveries.values.count { it.status == "POSTED" && (it.postedAt ?: Long.MIN_VALUE) >= since }

    override suspend fun deliveryStatus(id: Long): String? = deliveries[id]?.status

    override suspend fun event(id: Long): NotificationEventEntity? = events[id]

    override suspend fun eventByKey(key: String): NotificationEventEntity? =
        events.values.firstOrNull { it.eventKey == key }

    override suspend fun insertEvent(event: NotificationEventEntity): Long {
        if (events.values.any { it.eventKey == event.eventKey }) return -1L
        val id = nextId++
        events[id] = event.copy(id = id)
        return id
    }

    override suspend fun insertDelivery(delivery: NotificationDeliveryEntity): Long {
        if (delivery.eventId in deliveries) return -1L
        deliveries[delivery.eventId] = delivery
        return delivery.eventId
    }

    override suspend fun setEventStatus(key: String, status: String) {
        val found = events.values.firstOrNull { it.eventKey == key } ?: return
        events[found.id] = found.copy(status = status)
    }

    override suspend fun updateEvent(key: String, payload: String, occurredAt: Long) {
        updateEventCalls++
        val found = events.values.firstOrNull { it.eventKey == key } ?: return
        events[found.id] = found.copy(payload = payload, occurredAt = occurredAt)
    }

    override suspend fun androidIdUsed(id: Int): Boolean =
        deliveries.values.any { it.androidId == id }

    override suspend fun claim(ids: List<Long>, at: Long, lease: Long): Int {
        claimCalls++
        var claimed = 0
        ids.forEach { id ->
            val row = deliveries[id] ?: return@forEach
            val lastAttempt = row.lastAttemptAt
            if (row.status in setOf("PENDING", "FAILED") && (lastAttempt == null || lastAttempt < lease)) {
                deliveries[id] = row.copy(lastAttemptAt = at)
                claimed++
            }
        }
        return claimed
    }

    override suspend fun assignAndroidId(id: Long, androidId: Int): Int {
        assignAttempts++
        val row = deliveries[id]
        return if (row != null && row.androidId == null) {
            deliveries[id] = row.copy(androidId = androidId)
            1
        } else {
            0
        }
    }

    override suspend fun androidIdOf(id: Long): Int? = deliveries[id]?.androidId

    override suspend fun markPosted(id: Long, androidId: Int, channel: String, at: Long) {
        val row = deliveries[id] ?: return
        deliveries[id] = row.copy(
            status = "POSTED",
            postedAt = at,
            androidId = androidId,
            channel = channel,
            error = null,
        )
    }

    override suspend fun markPostedGrouped(id: Long, channel: String, at: Long) {
        val row = deliveries[id] ?: return
        deliveries[id] = row.copy(
            status = "POSTED",
            postedAt = at,
            androidId = null,
            channel = channel,
            error = null,
        )
    }

    override suspend fun markFailed(ids: List<Long>, at: Long, error: String) {
        ids.forEach { id ->
            val row = deliveries[id] ?: return@forEach
            deliveries[id] = row.copy(status = "FAILED", error = error, lastAttemptAt = at)
        }
    }

    override suspend fun cancelUnfollowed(): Int {
        var cancelled = 0
        events.values.toList().forEach { event ->
            val delivery = deliveries[event.id] ?: return@forEach
            val applies = event.status == "ACTIVE" &&
                delivery.status in setOf("PENDING", "FAILED") &&
                event.kind != "test" &&
                (event.mediaId to event.mediaType) !in followed
            if (applies) {
                events[event.id] = event.copy(status = "CANCELLED")
                cancelled++
            }
        }
        return cancelled
    }

    override suspend fun cancelEvent(id: Long) {
        val found = events[id] ?: return
        if (found.status == "ACTIVE") {
            events[id] = found.copy(status = "CANCELLED")
        }
    }

    override suspend fun cancelledBefore(cutoff: Long): List<Long> =
        events.values
            .filter { it.status != "ACTIVE" && it.detectedAt < cutoff }
            .map { it.id }

    override suspend fun postedBefore(cutoff: Long): List<Long> =
        events.values
            .filter { event ->
                val delivery = deliveries[event.id]
                delivery != null &&
                    delivery.status == "POSTED" &&
                    (delivery.postedAt ?: Long.MAX_VALUE) < cutoff
            }
            .map { it.id }

    override suspend fun deleteEvents(ids: List<Long>) {
        ids.forEach { events.remove(it) }
    }

    override suspend fun deleteDeliveries(ids: List<Long>) {
        ids.forEach { deliveries.remove(it) }
    }
}
