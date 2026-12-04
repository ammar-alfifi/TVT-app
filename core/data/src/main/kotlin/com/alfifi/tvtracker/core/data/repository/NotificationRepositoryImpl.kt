package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toFollowEntity
import com.alfifi.tvtracker.core.data.notification.BadgeDetector
import com.alfifi.tvtracker.core.data.notification.NotificationCoordinator
import com.alfifi.tvtracker.core.data.notification.NotificationSettingsStore
import com.alfifi.tvtracker.core.data.notification.NotificationStore
import com.alfifi.tvtracker.core.data.notification.WatchedEpisodeSource
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventStatus
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.notifications.NotificationTray
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The one seam used by the centre, the workers, the details screen and app startup. */
@Suppress("TooManyFunctions") // four read/write faces plus the two commands in one injected seam.
@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val store: NotificationStore,
    private val coordinator: NotificationCoordinator,
    private val badgeDetector: BadgeDetector,
    private val settings: NotificationSettingsStore,
    private val follows: NotificationFollowDao,
    private val cursors: NotificationCursorDao,
    private val transactions: TransactionRunner,
    private val watched: WatchedEpisodeSource,
    private val tray: NotificationTray,
    private val clock: Clock,
) : NotificationRepository {

    override fun observeInbox(now: Long, limit: Int): Flow<List<InboxNotification>> =
        store.observeInbox(now, limit)

    override fun observeUnreadCount(now: Long): Flow<Int> = store.observeUnreadCount(now)

    override fun observeUnreadCounts(now: Long): Flow<NotificationUnreadCounts> =
        store.observeUnreadCounts(now)

    override fun searchInbox(pattern: String, now: Long, limit: Int): Flow<List<InboxNotification>> {
        val escaped = searchPattern(pattern)
        if (escaped.isEmpty()) return flowOf(emptyList())
        return store.search(escaped, now, limit)
    }

    override suspend fun get(id: Long): InboxNotification? = store.get(id)

    override fun observePreferences(): Flow<NotificationPreferences> = settings.preferences

    override fun observeSubscriptions(): Flow<List<FollowedTitle>> =
        follows.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeSubscription(mediaId: Long, mediaType: String): Flow<FollowedTitle?> =
        follows.observeForMedia(mediaId, mediaType).map { it?.toDomain() }

    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean {
        if (!subscribed) {
            follows.remove(media.mediaId, media.mediaType)
            return false
        }
        val existing = follows.get(media.mediaId, media.mediaType)
        val fresh = media.toFollowEntity(nowMillis())
        follows.upsert(
            if (existing == null) {
                fresh
            } else {
                fresh.copy(
                    createdAt = existing.createdAt,
                    notifyEpisodes = existing.notifyEpisodes,
                    notifyPremieres = existing.notifyPremieres,
                    notifyUpcoming = existing.notifyUpcoming,
                    primed = existing.primed,
                    lastSeenSeason = existing.lastSeenSeason,
                    lastSeenEpisode = existing.lastSeenEpisode,
                    nextAirAt = existing.nextAirAt,
                )
            },
        )
        return true
    }

    override suspend fun toggleSubscription(media: MediaSummary): Boolean =
        setSubscribed(media, follows.get(media.mediaId, media.mediaType) == null)

    override suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean) =
        follows.setFollowEnabled(mediaId, mediaType, enabled)

    override suspend fun unfollow(mediaId: Long, mediaType: String) =
        follows.remove(mediaId, mediaType)

    override suspend fun updatePreferences(preferences: NotificationPreferences) =
        settings.update(preferences)

    override suspend fun scan(force: Boolean): NotificationScanSummary {
        val preferences = settings.preferences.first()
        val now = nowMillis()
        val due = force || preferences.enabled && cursors.get(LAST_SCAN_CURSOR)?.updatedAt
            ?.let { now - it >= preferences.scanIntervalHours * HOUR_MILLIS } != false
        if (!preferences.enabled || !due) return NotificationScanSummary(0, 0, null)
        val summary = coordinator.scan(follows.all().map { it.toDomain() }, preferences)
        cursors.put(NotificationCursorEntity(LAST_SCAN_CURSOR, now.toString(), now))
        return summary
    }

    override suspend fun processOutbox(): Int {
        val result = badgeDetector.detect(emptyMap())
        return store.commit(result.candidates, nowMillis())
    }

    /** A watch, a changed airing or an unfollow cancels the event and withdraws it from the tray. */
    override suspend fun reconcile() {
        val now = nowMillis()
        val all = store.activeEvents(
            listOf(
                NotificationKind.NEW_EPISODE.raw,
                NotificationKind.SEASON_PREMIERE.raw,
                NotificationKind.UPCOMING_EPISODE.raw,
                NotificationKind.SEASON_ANNOUNCED.raw,
                NotificationKind.BACKLOG.raw,
            ),
        )
        all.forEach { event ->
            val invalid = when (event.kind) {
                NotificationKind.UPCOMING_EPISODE, NotificationKind.SEASON_ANNOUNCED ->
                    event.occurredAt <= now
                NotificationKind.NEW_EPISODE, NotificationKind.SEASON_PREMIERE,
                NotificationKind.BACKLOG -> {
                    val payload = event.payload as? EventPayload.Episode
                    val media = event.target as? EventTarget.Media
                    when {
                        payload == null || media == null -> false
                        follows.get(media.mediaId, media.mediaType) == null -> true
                        else -> "S${payload.season}E${payload.number}" in watched.codes(media.mediaId)
                    }
                }
                else -> false
            }
            if (invalid) withdraw(event.key)
        }
    }

    override suspend fun cancelInvalidEvents() = reconcile()

    private suspend fun withdraw(key: EventKey) {
        val item = store.get(eventIdByKey(key)) ?: return
        if (item.deliveryStatus == DeliveryStatus.POSTED) tray.cancel(item.androidId)
        store.setStatus(key, EventStatus.CANCELLED)
    }

    override suspend fun createTestEvent(): InboxNotification {
        val requestId = UUID.randomUUID().toString()
        val key = EventKey.reading("test_$requestId")
        val now = nowMillis()
        store.commit(
            listOf(
                NotificationCandidate(
                    key = key,
                    kind = NotificationKind.TEST,
                    target = EventTarget.None,
                    payload = EventPayload.Test,
                    occurredAt = now,
                ),
            ),
            now,
        )
        val id = eventIdByKey(key)
        store.ensureAndroidId(id)
        return store.get(id) ?: error("The test event could not be stored")
    }

    override suspend fun pendingForDelivery(): List<InboxNotification> = store.pending(nowMillis())

    override suspend fun deliveredSince(since: Long): Int = store.deliveredSince(since)

    override suspend fun claim(ids: List<Long>, at: Long): List<Long> {
        val claimed = store.claim(ids, at)
        claimed.forEach { store.ensureAndroidId(it) }
        return claimed
    }

    override suspend fun markDelivered(ids: List<Long>, at: Long) {
        ids.forEach { store.markPosted(it, at) }
    }

    override suspend fun markFailed(ids: List<Long>, at: Long, error: String) =
        store.markFailed(ids, at, error)

    override suspend fun markSystemPosted(id: Long, androidId: Int, channel: String, at: Long) {
        store.assignSystemPost(id, androidId, channel, at)
    }

    override suspend fun markDismissed(id: Long) = store.markDismissed(id)

    override suspend fun markRead(id: Long) = store.markRead(id, nowMillis())

    override suspend fun markUnread(id: Long) = store.markUnread(id)

    override suspend fun markAllRead() = store.markAllRead(nowMillis())

    override suspend fun snooze(id: Long, until: Long) = store.snooze(id, until)

    override suspend fun softDelete(id: Long) = store.softDelete(id, nowMillis())

    override suspend fun softDeleteAll() = store.softDeleteAll(nowMillis())

    override suspend fun restore(id: Long) = store.restore(id)

    override suspend fun restoreAll() = store.restoreAll()

    override suspend fun prune(at: Long) = store.prune(at)

    override fun nowMillis(): Long = clock.millis()

    override fun zone(): ZoneId = clock.zone

    private suspend fun eventIdByKey(key: EventKey): Long {
        // The store looks a key up once; no read-model projection is involved.
        return store.idFor(key)
    }

    private fun minuteTicks(): Flow<Long> = flow {
        while (true) {
            emit(nowMillis())
            delay(TICK_MILLIS)
        }
    }

    private fun searchPattern(query: String): String {
        val term = query.trim()
        if (term.isEmpty()) return ""
        val escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return "%$escaped%"
    }

    private companion object {
        const val LAST_SCAN_CURSOR = "notification.scan.at"
        const val HOUR_MILLIS = 60 * 60 * 1000L
        const val TICK_MILLIS = 60_000L
    }
}
