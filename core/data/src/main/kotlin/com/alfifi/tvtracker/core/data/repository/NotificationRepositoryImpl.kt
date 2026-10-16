package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toAppNotification
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toSubscriptionEntity
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationHistoryDao
import com.alfifi.tvtracker.core.database.dao.NotificationStateDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.NotificationStateEntity
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notification centre store.
 *
 * Reads/writes are thin Room/DataStore flows; the checking itself is delegated to
 * [NotificationEngine]. The global check interval lives here (the web's `notification_last_check`)
 * so a scheduled run that fires too early is a no-op, while "check now" passes `force = true`.
 */
@Suppress("TooManyFunctions") // reads, writes and the interval gate all belong to this store.
@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val userMediaDao: UserMediaDao,
    private val subscriptionDao: SubscriptionDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val episodeDao: EpisodeDao,
    private val badgeDao: BadgeDao,
    private val historyDao: NotificationHistoryDao,
    private val stateDao: NotificationStateDao,
    private val tmdbApi: TmdbApi,
    private val settingsStore: NotificationSettingsStore,
    private val clock: Clock,
) : NotificationRepository {

    private val engine = NotificationEngine(
        userMediaDao = userMediaDao,
        subscriptionDao = subscriptionDao,
        favoritePersonDao = favoritePersonDao,
        episodeDao = episodeDao,
        badgeDao = badgeDao,
        historyDao = historyDao,
        stateDao = stateDao,
        tmdbApi = tmdbApi,
        clock = clock,
    )

    override fun observeHistory(limit: Int): Flow<List<AppNotification>> =
        historyDao.observeRecent(limit).map { rows ->
            val now = clock.millis()
            rows.map { it.toAppNotification() }.filterNot { it.isSnoozed(now) }
        }

    override fun observeUnreadCount(): Flow<Int> = historyDao.observeUnreadCount(clock.millis())

    override fun observeSettings(): Flow<NotificationSettings> = settingsStore.settings

    override fun observeSubscriptions(): Flow<List<NotificationSubscription>> =
        subscriptionDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeSubscription(mediaId: Long, mediaType: String): Flow<NotificationSubscription?> =
        subscriptionDao.observeForMedia(mediaId, mediaType).map { it?.toDomain() }

    override suspend fun setSubscribed(
        media: MediaSummary,
        subscribed: Boolean,
        seasonCount: Int?,
    ): Boolean = if (subscribed) {
        subscriptionDao.upsert(media.toSubscriptionEntity(clock.millis(), seasonCount))
        true
    } else {
        subscriptionDao.remove(media.mediaId, media.mediaType)
        false
    }

    override suspend fun toggleSubscription(media: MediaSummary, seasonCount: Int?): Boolean =
        setSubscribed(
            media = media,
            subscribed = subscriptionDao.get(media.mediaId, media.mediaType) == null,
            seasonCount = seasonCount,
        )

    override suspend fun updateSettings(settings: NotificationSettings) = settingsStore.update(settings)

    override suspend fun checkNow(force: Boolean): List<AppNotification> {
        val settings = settingsStore.settings.first()
        val now = clock.millis()
        val due = settings.enabled && (force || isIntervalReached(settings, now))
        if (!due) return emptyList()
        stateDao.put(NotificationStateEntity(key = KEY_LAST_CHECK, value = now.toString(), updatedAt = now))
        val found = engine.run(settings)
        return deliverable(settings, found, now)
    }

    /**
     * Delivery discipline (MODIFICATIONS §7.3): nothing leaves during quiet hours, and no more than
     * [NotificationSettings.dailyCap] service notifications per day. Everything found is already in
     * the in-app centre; this only gates the system notifications.
     */
    private suspend fun deliverable(
        settings: NotificationSettings,
        found: List<AppNotification>,
        now: Long,
    ): List<AppNotification> {
        val hour = LocalTime.ofInstant(Instant.ofEpochMilli(now), clock.zone).hour
        val dayStart = LocalDate.now(clock).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        val deliveredBefore = (historyDao.countSince(dayStart) - found.size).coerceAtLeast(0)
        val remaining = (settings.dailyCap - deliveredBefore).coerceAtLeast(0)
        return if (found.isEmpty() || settings.isQuietHour(hour)) {
            emptyList()
        } else {
            found.sortedByDescending { it.priority.ordinal }.take(remaining)
        }
    }

    override suspend fun markRead(id: Long) = historyDao.markRead(id)

    override suspend fun snooze(id: Long, until: Long) = historyDao.snooze(id, until)

    override suspend fun markAllRead() = historyDao.markAllRead()

    override suspend fun delete(id: Long) = historyDao.delete(id)

    override suspend fun clearHistory() = historyDao.deleteAll()

    override suspend fun pruneOlderThan(maxAgeDays: Int) =
        historyDao.pruneOlderThan(clock.millis() - maxAgeDays * DAY_MILLIS)

    private suspend fun isIntervalReached(settings: NotificationSettings, now: Long): Boolean {
        val last = stateDao.get(KEY_LAST_CHECK)?.toLongOrNull() ?: return true
        return now - last >= settings.checkIntervalHours * HOUR_MILLIS
    }

    private companion object {
        const val KEY_LAST_CHECK = "notification_last_check"
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 24 * HOUR_MILLIS
    }
}
