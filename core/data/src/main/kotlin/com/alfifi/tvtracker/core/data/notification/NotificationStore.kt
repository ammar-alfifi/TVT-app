package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationInboxRow
import com.alfifi.tvtracker.core.database.dao.NotificationStoreDao
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity
import com.alfifi.tvtracker.core.database.entity.NotificationInboxStateEntity
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventStatus
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.notifications.NotificationTray
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * All notification storage goes through here: one event row, one inbox state and one delivery row,
 * written together. Every surface maps the same row through the same renderer.
 */
@Suppress("TooManyFunctions") // one storage operation per command from the repository facade.
@Singleton
class NotificationStore @Inject constructor(
    private val dao: NotificationStoreDao,
    private val renderer: NotificationRenderer,
    private val clock: Clock,
    private val transactions: TransactionRunner,
    private val tray: NotificationTray,
) {

    fun observeInbox(now: Long, limit: Int): Flow<List<InboxNotification>> =
        dao.observeInbox(now, limit).map { rows -> rows.map(::present) }

    fun search(pattern: String, now: Long, limit: Int): Flow<List<InboxNotification>> =
        dao.search(pattern, now, limit).map { rows -> rows.map(::present) }

    fun observeUnreadCount(now: Long): Flow<Int> = dao.observeUnreadCount(now)

    fun observeUnreadCounts(now: Long): Flow<NotificationUnreadCounts> =
        dao.observeUnreadCounts(now).map { rows ->
            NotificationUnreadCounts(
                rows.groupBy { NotificationKind.fromRaw(it.kind).category }
                    .mapValues { (_, values) -> values.sumOf { it.count } },
            )
        }

    suspend fun get(id: Long): InboxNotification? = dao.inboxRow(id)?.let(::present)

    suspend fun pending(now: Long): List<InboxNotification> =
        dao.pendingForDelivery(now).map(::present)

    suspend fun event(id: Long): NotificationEvent? = dao.event(id)?.let(::domainEvent)

    suspend fun idFor(key: EventKey): Long = dao.eventByKey(key.value)?.id ?: -1L

    suspend fun activeEvents(kinds: List<String>): List<NotificationEvent> =
        dao.activeEvents(kinds).map(::domainEvent)

    /** Short transaction, no network: a crash between insertions and a cursor write is harmless. */
    suspend fun commit(candidates: List<NotificationCandidate>, detectedAt: Long): Int {
        var inserted = 0
        transactions.run {
            candidates.forEach { candidate ->
                val prior = candidate.replaces?.let { dao.eventByKey(it.value) }
                val id = dao.insertEvent(
                    NotificationEventEntity(
                        eventKey = candidate.key.value,
                        kind = candidate.kind.raw,
                        targetType = targetType(candidate.target),
                        targetId = targetId(candidate.target),
                        mediaType = mediaType(candidate.target),
                        payload = NotificationPayloadCodec.encode(candidate.payload),
                        searchText = NotificationPayloadCodec.searchText(candidate.key, candidate.payload),
                        occurredAt = candidate.occurredAt,
                        detectedAt = detectedAt,
                    ),
                )
                if (id == INSERT_CONFLICT) return@forEach
                inserted++
                dao.insertInboxState(NotificationInboxStateEntity(eventId = id))
                dao.insertDelivery(
                    NotificationDeliveryEntity(
                        eventId = id,
                        status = DeliveryStatus.PENDING.name,
                    ),
                )
                if (prior != null) {
                    val delivery = dao.delivery(prior.id)
                    if (delivery?.status == DeliveryStatus.POSTED.name) {
                        tray.cancel(delivery.androidId)
                        dao.markDismissed(prior.id)
                    }
                    dao.setEventStatus(prior.eventKey, EventStatus.REPLACED.name)
                }
            }
        }
        return inserted
    }

    suspend fun updatePayload(key: EventKey, payload: EventPayload) {
        dao.updatePayload(key.value, NotificationPayloadCodec.encode(payload))
    }

    suspend fun setStatus(key: EventKey, status: EventStatus) =
        dao.setEventStatus(key.value, status.name)

    suspend fun markRead(id: Long, at: Long) = dao.markRead(id, at)

    suspend fun markUnread(id: Long) = dao.markUnread(id)

    suspend fun markAllRead(at: Long) = dao.markAllRead(at)

    suspend fun snooze(id: Long, until: Long) = dao.snooze(id, until)

    suspend fun softDelete(id: Long, at: Long) = dao.softDelete(id, at)

    suspend fun softDeleteAll(at: Long) = dao.softDeleteAll(at)

    suspend fun restore(id: Long) = dao.restore(id)

    suspend fun restoreAll() = dao.restoreAll()

    suspend fun delete(ids: List<Long>) {
        if (ids.isEmpty()) return
        transactions.run {
            dao.deleteDeliveries(ids)
            dao.deleteInboxStates(ids)
            dao.deleteEvents(ids)
        }
    }

    suspend fun deliveredSince(since: Long): Int = dao.deliveredSince(since)

    suspend fun claim(ids: List<Long>, at: Long): List<Long> {
        if (ids.isEmpty() || dao.claim(ids, at, at - CLAIM_LEASE_MILLIS) == 0) return emptyList()
        return dao.pendingIds(ids, at)
    }

    /** Allocated before publishing so the same event always owns one stable Android id. */
    suspend fun ensureAndroidId(id: Long): Int {
        val existing = dao.delivery(id)?.androidId
        if (existing != null) return existing
        val allocated = allocateAndroidId(id)
        dao.assignAndroidId(id, allocated)
        return allocated
    }

    suspend fun markPosted(id: Long, at: Long): Int? {
        val existing = dao.delivery(id) ?: return null
        val androidId = existing.androidId ?: allocateAndroidId(id)
        dao.markPosted(id, androidId, channelFor(id), at)
        return androidId
    }

    suspend fun markFailed(ids: List<Long>, at: Long, error: String) =
        dao.markFailed(ids, at, error.take(ERROR_LENGTH))

    suspend fun markDismissed(id: Long) = dao.markDismissed(id)

    suspend fun assignSystemPost(id: Long, androidId: Int, channel: String, at: Long) =
        dao.markPosted(id, androidId, channel, at)

    suspend fun prune(at: Long) {
        val cutoff = at - RETENTION_MILLIS
        val expired = (dao.retainedBefore(cutoff) + dao.cancelledBefore(cutoff)).distinct()
        expired.forEach { id ->
            val delivery = dao.delivery(id)
            if (delivery?.status == DeliveryStatus.POSTED.name) tray.cancel(delivery.androidId)
        }
        delete(expired)
    }

    private suspend fun channelFor(id: Long): String {
        val event = dao.event(id) ?: return renderer.channel(NotificationKind.UNKNOWN)
        return renderer.channel(NotificationKind.fromRaw(event.kind))
    }

    private suspend fun allocateAndroidId(eventId: Long): Int {
        var candidate = (eventId % ANDROID_ID_SPACE).toInt() + ANDROID_ID_OFFSET
        while (dao.androidIdUsed(candidate)) {
            candidate++
        }
        return candidate
    }

    private fun present(row: NotificationInboxRow): InboxNotification {
        val event = domainEvent(row)
        val copy = renderer.copy(event)
        val payload = event.payload
        return InboxNotification(
            id = row.eventId,
            eventKey = event.key.value,
            kind = event.kind,
            title = copy.title,
            body = copy.body,
            mediaId = (event.target as? EventTarget.Media)?.mediaId,
            mediaType = mediaType(event.target),
            posterPath = (payload as? EventPayload.Episode)?.artPath
                ?: (payload as? EventPayload.Season)?.artPath
                ?: (payload as? EventPayload.PersonWork)?.artPath,
            priority = candidatePriority(event.kind, payload),
            occurredAt = event.occurredAt,
            readAt = row.readAt,
            snoozedUntil = row.snoozedUntil,
            deliveredAt = row.postedAt,
            episode = episodeOf(payload),
            deliveryStatus = DeliveryStatus.valueOf(row.deliveryStatus ?: DeliveryStatus.PENDING.name),
            androidId = row.androidId,
            eventStatus = EventStatus.valueOf(row.status),
            legacy = payload is EventPayload.Legacy,
        )
    }

    private fun domainEvent(row: NotificationInboxRow): NotificationEvent = NotificationEvent(
        id = row.eventId,
        key = EventKey.reading(row.eventKey),
        kind = NotificationKind.fromRaw(row.kind),
        target = target(row.targetType, row.targetId, row.mediaType),
        payload = NotificationPayloadCodec.decode(row.payload, row.legacyTitle, row.legacyBody),
        occurredAt = row.occurredAt,
        detectedAt = row.occurredAt,
        status = EventStatus.valueOf(row.status),
    )

    private fun domainEvent(entity: NotificationEventEntity): NotificationEvent = NotificationEvent(
        id = entity.id,
        key = EventKey.reading(entity.eventKey),
        kind = NotificationKind.fromRaw(entity.kind),
        target = target(entity.targetType, entity.targetId, entity.mediaType),
        payload = NotificationPayloadCodec.decode(entity.payload, entity.legacyTitle, entity.legacyBody),
        occurredAt = entity.occurredAt,
        detectedAt = entity.detectedAt,
        status = EventStatus.valueOf(entity.status),
    )

    private fun target(type: String, id: String?, mediaType: String?): EventTarget = when (type) {
        MEDIA -> id?.toLongOrNull()?.let { EventTarget.Media(it, mediaType.orEmpty()) }
            ?: EventTarget.None
        PERSON -> id?.toLongOrNull()?.let { id -> EventTarget.Person(id) } ?: EventTarget.None
        BADGE -> id?.let { EventTarget.Badge(it, mediaType.orEmpty()) } ?: EventTarget.None
        else -> EventTarget.None
    }

    private fun targetType(target: EventTarget): String = when (target) {
        is EventTarget.Media -> MEDIA
        is EventTarget.Person -> PERSON
        is EventTarget.Badge -> BADGE
        EventTarget.None -> NONE
    }

    private fun targetId(target: EventTarget): String? = when (target) {
        is EventTarget.Media -> target.mediaId.toString()
        is EventTarget.Person -> target.personId.toString()
        is EventTarget.Badge -> target.badgeId
        EventTarget.None -> null
    }

    private fun mediaType(target: EventTarget): String? = when (target) {
        is EventTarget.Media -> target.mediaType
        is EventTarget.Badge -> target.tier
        else -> null
    }

    private fun episodeOf(payload: EventPayload) = (payload as? EventPayload.Episode)?.let {
        com.alfifi.tvtracker.core.domain.notification.EpisodeRef(
            id = it.episodeId,
            title = it.title,
            season = it.season,
            number = it.number,
            seasonTotal = it.seasonTotal,
            released = it.released,
        )
    }

    private fun candidatePriority(kind: NotificationKind, payload: EventPayload) = when {
        kind == NotificationKind.SEASON_PREMIERE -> NotificationPriority.HIGH
        kind == NotificationKind.UPCOMING_EPISODE &&
            (payload as? EventPayload.Episode)?.airAt?.let { it - clock.millis() <= HIGH_WINDOW } == true ->
            NotificationPriority.HIGH
        kind == NotificationKind.FAVORITE_WORK || kind == NotificationKind.WEEKLY_DIGEST ||
            kind == NotificationKind.ACHIEVEMENT -> NotificationPriority.LOW
        else -> NotificationPriority.NORMAL
    }

    private companion object {
        const val MEDIA = "MEDIA"
        const val PERSON = "PERSON"
        const val BADGE = "BADGE"
        const val NONE = "NONE"
        const val INSERT_CONFLICT = -1L
        const val CLAIM_LEASE_MILLIS = 60_000L
        const val ANDROID_ID_SPACE = 900_000
        const val ANDROID_ID_OFFSET = 100_000
        const val ERROR_LENGTH = 200
        const val HIGH_WINDOW = 6 * 60 * 60 * 1000L
        const val RETENTION_MILLIS = 120L * 24 * 60 * 60 * 1000
    }
}
