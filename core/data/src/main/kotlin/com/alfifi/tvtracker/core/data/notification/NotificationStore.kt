package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationEventRow
import com.alfifi.tvtracker.core.database.dao.NotificationStoreDao
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.EVENT_RETENTION_DAYS
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventStatus
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.NOTIFICATION_CLAIM_LEASE_MILLIS
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import java.util.concurrent.ThreadLocalRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Storage of semantic events and this device's delivery ledger. The identity (eventKey) is the first
 * line of duplicate defence; a moved release rewrites the row instead of adding a second one.
 */
@Singleton
@Suppress("TooManyFunctions") // one method per storage operation of the same table family.
class NotificationStore @Inject constructor(
    private val dao: NotificationStoreDao,
    private val transactions: TransactionRunner,
) {

    /** Returns how many *new* events were stored. Existing identities keep their delivery state. */
    suspend fun commit(candidates: List<NotificationCandidate>, now: Long): Int {
        var inserted = 0
        transactions.run {
            candidates.forEach { candidate ->
                val id = dao.insertEvent(candidate.toEntity(now))
                if (id > 0) {
                    inserted++
                    dao.insertDelivery(NotificationDeliveryEntity(eventId = id))
                } else {
                    val existing = dao.eventByKey(candidate.key.value) ?: return@forEach
                    val delivery = dao.deliveryStatus(existing.id)
                    if (delivery != null && delivery != DeliveryStatus.POSTED.name) {
                        dao.updateEvent(
                            key = candidate.key.value,
                            payload = NotificationPayloadCodec.encode(candidate.payload),
                            occurredAt = candidate.occurredAt,
                        )
                    }
                }
            }
        }
        return inserted
    }

    suspend fun pending(): List<PendingNotification> =
        dao.pending().mapNotNull { it.toPending() }

    /** A stable Android id per event: allocated once, never reused. */
    suspend fun assignAndroidId(row: PendingNotification): PendingNotification {
        // Availability check, allocation and the conditional write are one transaction: two
        // concurrent readers of the same pending row must converge on the stored id, not each
        // mint (and post under) a private number. Losing the race falls back to that stored id.
        var allocated: Int? = row.androidId
        if (allocated == null) {
            transactions.run {
                val candidate = generateSequence { ThreadLocalRandom.current().nextInt(1, MAX_ANDROID_ID) }
                    .take(ID_ATTEMPTS)
                    .firstOrNull { !dao.androidIdUsed(it) }
                if (candidate != null && dao.assignAndroidId(row.event.id, candidate) == 1) {
                    allocated = candidate
                }
            }
        }
        val resolved = allocated ?: dao.androidIdOf(row.event.id)
        return if (resolved == null) row else row.copy(androidId = resolved)
    }

    /**
     * Claims [ids] under a fresh lease and returns only the ones this caller actually took.
     *
     * The claim is one UPDATE per id: the DAO's row count is the verdict for that id, so a
     * racing worker that loses the lease race gets nothing back for it and cannot publish a
     * second copy. (Returning the input list wholesale — the old behaviour — silently
     * discarded the lease guard the two delivery workers rely on.)
     */
    suspend fun claim(ids: List<Long>, at: Long): List<Long> {
        if (ids.isEmpty()) return emptyList()
        val claimed = mutableListOf<Long>()
        transactions.run {
            ids.forEach { id ->
                if (dao.claim(listOf(id), at, at - NOTIFICATION_CLAIM_LEASE_MILLIS) == 1) claimed += id
            }
        }
        return claimed
    }

    /** The first event of a posted group holds the Android id; its siblings share the group. */
    suspend fun markDelivered(ids: List<Long>, androidId: Int?, channel: String, at: Long) {
        if (ids.isEmpty()) return
        // One transaction for the whole group: a worker dying between the leader and its
        // siblings used to leave the leader POSTED and the rest PENDING, to be re-posted alone
        // under a fresh Android id.
        transactions.run {
            if (androidId != null) dao.markPosted(ids.first(), androidId, channel, at)
            ids.drop(1).forEach { dao.markPostedGrouped(it, channel, at) }
        }
    }

    suspend fun markFailed(ids: List<Long>, at: Long, error: String) =
        dao.markFailed(ids, at, error.take(ERROR_LIMIT))

    suspend fun createTestEvent(now: Long): NotificationEvent {
        val candidate = NotificationCandidate(
            key = EventKey.of("test", now.toString()),
            kind = NotificationKind.TEST,
            target = EventTarget(0, EventTarget.TV),
            payload = EventPayload.Test,
            occurredAt = now,
        )
        val id = dao.insertEvent(candidate.toEntity(now))
        if (id <= 0) {
            // Same-millisecond double tap: the identity already exists (IGNORE), reuse it.
            return requireNotNull(dao.eventByKey(candidate.key.value)).toDomain()
        }
        dao.insertDelivery(NotificationDeliveryEntity(eventId = id))
        return requireNotNull(dao.event(id)).toDomain()
    }

    suspend fun cancelInvalid(): Int = dao.cancelUnfollowed()

    suspend fun cancelEvent(id: Long) = dao.cancelEvent(id)

    /** Retention: delivered events older than the window, plus cancelled events after one day. */
    suspend fun prune(now: Long) {
        val deliveredCutoff = now - EVENT_RETENTION_DAYS * DAY_MILLIS
        val stale = dao.postedBefore(deliveredCutoff) + dao.cancelledBefore(now - DAY_MILLIS)
        if (stale.isEmpty()) return
        transactions.run {
            dao.deleteDeliveries(stale)
            dao.deleteEvents(stale)
        }
    }

    private fun NotificationCandidate.toEntity(now: Long): NotificationEventEntity =
        NotificationEventEntity(
            eventKey = key.value,
            kind = kind.raw,
            mediaId = target.mediaId,
            mediaType = target.mediaType,
            payload = NotificationPayloadCodec.encode(payload),
            occurredAt = occurredAt,
            detectedAt = now,
        )

    private fun NotificationEventEntity.toDomain(): NotificationEvent = NotificationEvent(
        id = id,
        key = EventKey.reading(eventKey),
        kind = NotificationKind.fromRaw(kind),
        target = EventTarget(mediaId, mediaType),
        payload = NotificationPayloadCodec.decode(payload) ?: EventPayload.Test,
        occurredAt = occurredAt,
        detectedAt = detectedAt,
        status = if (status == EventStatus.CANCELLED.name) EventStatus.CANCELLED else EventStatus.ACTIVE,
    )

    private fun NotificationEventRow.toPending(): PendingNotification? {
        val payload = NotificationPayloadCodec.decode(payload) ?: return null
        val event = NotificationEvent(
            id = eventId,
            key = EventKey.reading(eventKey),
            kind = NotificationKind.fromRaw(kind),
            target = EventTarget(mediaId, mediaType),
            payload = payload,
            occurredAt = occurredAt,
            detectedAt = detectedAt,
            status = if (status == EventStatus.CANCELLED.name) EventStatus.CANCELLED else EventStatus.ACTIVE,
        )
        return PendingNotification(
            event = event,
            // FAILED stays FAILED: delivery reschedules only PENDING, so folding failures
            // back into PENDING re-armed them for an immediate (and endless) retry loop.
            status = when (deliveryStatus) {
                DeliveryStatus.POSTED.name -> DeliveryStatus.POSTED
                DeliveryStatus.FAILED.name -> DeliveryStatus.FAILED
                else -> DeliveryStatus.PENDING
            },
            androidId = androidId,
            channel = channel,
        )
    }

    private companion object {
        const val MAX_ANDROID_ID = 2_000_000_000
        const val ID_ATTEMPTS = 16
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val ERROR_LIMIT = 300
    }
}
