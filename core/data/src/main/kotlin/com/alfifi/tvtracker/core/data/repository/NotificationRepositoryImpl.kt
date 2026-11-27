package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toEntity
import com.alfifi.tvtracker.core.data.mapper.toSubscriptionEntity
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationCheckpointDao
import com.alfifi.tvtracker.core.database.dao.NotificationInboxDao
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.NotificationCheckpointEntity
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationDraft
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.NotificationText
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Storage + orchestration for the notification centre. Generation is delegated to
 * [NotificationEngine]; reads stay thin Room flows so every surface sees the same rows.
 */
@Suppress("TooManyFunctions") // reads, writes, and the scan gate belong to one store.
@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val inboxDao: NotificationInboxDao,
    private val subscriptionDao: NotificationSubscriptionDao,
    private val checkpointDao: NotificationCheckpointDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val badgeDao: BadgeDao,
    private val episodeDao: EpisodeDao,
    private val userMediaDao: UserMediaDao,
    tmdbApi: TmdbApi,
    private val preferencesStore: NotificationPreferencesStore,
    private val text: NotificationText,
    private val clock: Clock,
    private val transactionRunner: TransactionRunner,
) : NotificationRepository {

    private val engine = NotificationEngine(
        inboxDao = inboxDao,
        subscriptionDao = subscriptionDao,
        checkpointDao = checkpointDao,
        favoritePersonDao = favoritePersonDao,
        badgeDao = badgeDao,
        episodeDao = episodeDao,
        userMediaDao = userMediaDao,
        tmdbApi = tmdbApi,
        text = text,
        clock = clock,
        transactionRunner = transactionRunner,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeInbox(limit: Int): Flow<List<InboxNotification>> = minuteTicks()
        .flatMapLatest { now -> inboxDao.observeInbox(now, limit) }
        .map { rows -> rows.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeUnreadCount(): Flow<Int> = minuteTicks()
        .flatMapLatest { now -> inboxDao.observeUnreadCount(now) }

    /**
     * The DAO groups by the stored `kind`; the tabs think in categories, so two kinds that share a
     * category add up here instead of being exposed as separate buckets.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeUnreadCounts(): Flow<NotificationUnreadCounts> = minuteTicks()
        .flatMapLatest { now -> inboxDao.observeUnreadCountsByKind(now) }
        .map { rows ->
            NotificationUnreadCounts(
                byCategory = rows
                    .groupBy { row -> NotificationKind.fromRaw(row.kind).category }
                    .mapValues { (_, kinds) -> kinds.sumOf { it.count } },
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun searchInbox(query: String, limit: Int): Flow<List<InboxNotification>> {
        val pattern = notificationSearchPattern(query)
        if (pattern.isEmpty()) return flowOf(emptyList())
        return minuteTicks()
            .flatMapLatest { now -> inboxDao.search(pattern, now, limit) }
            .map { rows -> rows.map { it.toDomain() } }
    }

    override fun observePreferences(): Flow<NotificationPreferences> = preferencesStore.preferences

    override fun observeSubscriptions(): Flow<List<NotificationSubscription>> =
        subscriptionDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeSubscription(
        mediaId: Long,
        mediaType: String,
    ): Flow<NotificationSubscription?> =
        subscriptionDao.observeForMedia(mediaId, mediaType).map { it?.toDomain() }

    override suspend fun setSubscribed(media: MediaSummary, subscribed: Boolean): Boolean =
        if (subscribed) {
            subscriptionDao.upsert(media.toSubscriptionEntity(nowMillis()))
            true
        } else {
            subscriptionDao.remove(media.mediaId, media.mediaType)
            false
        }

    override suspend fun toggleSubscription(media: MediaSummary): Boolean =
        setSubscribed(
            media = media,
            subscribed = subscriptionDao.get(media.mediaId, media.mediaType) == null,
        )

    override suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean) =
        subscriptionDao.setSubscriptionEnabled(mediaId, mediaType, enabled)

    override suspend fun unfollow(mediaId: Long, mediaType: String) =
        subscriptionDao.remove(mediaId, mediaType)

    override suspend fun updatePreferences(preferences: NotificationPreferences) =
        preferencesStore.update(preferences)

    @Suppress("ReturnCount") // the two no-op guards are the interval contract.
    override suspend fun scan(force: Boolean): NotificationScanSummary {
        val preferences = preferencesStore.preferences.first()
        if (!preferences.enabled) {
            return NotificationScanSummary(discovered = 0, failed = 0, nextAirAt = null)
        }
        val now = nowMillis()
        if (!force) {
            val last = checkpointDao.get(LAST_SCAN_CHECKPOINT)?.toLongOrNull()
            if (last != null && now - last < preferences.scanIntervalHours * HOUR_MILLIS) {
                return NotificationScanSummary(discovered = 0, failed = 0, nextAirAt = null)
            }
        }
        val summary = engine.scan(preferences)
        checkpointDao.put(
            NotificationCheckpointEntity(
                key = LAST_SCAN_CHECKPOINT,
                value = now.toString(),
                updatedAt = now,
            ),
        )
        return summary
    }

    override suspend fun pendingForDelivery(since: Long): List<InboxNotification> =
        inboxDao.pendingForDelivery(since = since, now = nowMillis()).map { it.toDomain() }

    override suspend fun deliveredSince(since: Long): Int = inboxDao.deliveredSince(since)

    override suspend fun markDelivered(ids: List<Long>, at: Long) {
        if (ids.isNotEmpty()) inboxDao.markDelivered(ids, at)
    }

    override suspend fun get(id: Long): InboxNotification? = inboxDao.get(id)?.toDomain()

    override suspend fun markRead(id: Long) = inboxDao.markRead(id, nowMillis())

    override suspend fun markUnread(id: Long) = inboxDao.markUnread(id)

    override suspend fun markAllRead() = inboxDao.markAllRead(nowMillis())

    override suspend fun snooze(id: Long, until: Long) = inboxDao.snooze(id, until)

    override suspend fun delete(id: Long) = inboxDao.delete(id)

    override suspend fun clearInbox() = inboxDao.deleteAll()

    override suspend fun createTestNotification(): InboxNotification {
        val now = nowMillis()
        val eventKey = "test_${now}_${UUID.randomUUID()}"
        inboxDao.insert(
            NotificationDraft(
                eventKey = eventKey,
                kind = NotificationKind.TEST,
                title = text.title(NotificationKind.TEST),
                body = text.test(),
                priority = NotificationPriority.NORMAL,
            ).toEntity(now),
        )
        return inboxDao.findByEventKey(eventKey)?.toDomain()
            ?: error("The test notification could not be stored")
    }

    override suspend fun prune() {
        inboxDao.deleteOlderThan(nowMillis() - RETENTION_MILLIS)
    }

    override fun nowMillis(): Long = clock.millis()

    /**
     * Room only re-runs a query when the table changes, but a snooze expires with the clock. A
     * one-minute tick while the inbox is actually subscribed is enough to unhide it, and it costs
     * nothing when the screen is closed.
     */
    private fun minuteTicks(): Flow<Long> = flow {
        while (true) {
            emit(nowMillis())
            delay(SNOOZE_WAKE_TICK_MILLIS)
        }
    }

    private companion object {
        const val LAST_SCAN_CHECKPOINT = "notification.scan.at"
        const val HOUR_MILLIS = 60 * 60 * 1000L
        const val RETENTION_MILLIS = 120 * 24 * HOUR_MILLIS
        const val SNOOZE_WAKE_TICK_MILLIS = 60_000L
    }
}

/**
 * Wraps [query] in a `LIKE` pattern and escapes the metacharacters SQLite understands, so a user who
 * types `%`, `_` or a backslash searches for that character instead of matching everything. A blank
 * query yields an empty pattern; the caller then answers with no rows instead of the whole inbox.
 */
private fun notificationSearchPattern(query: String): String {
    val term = query.trim()
    if (term.isEmpty()) return ""
    val escaped = term
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
    return "%$escaped%"
}
