package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toFollowEntity
import com.alfifi.tvtracker.core.data.notification.NotificationCoordinator
import com.alfifi.tvtracker.core.data.notification.NotificationSettingsStore
import com.alfifi.tvtracker.core.data.notification.NotificationStore
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The one seam used by the notifications tab, the workers, the details screen and app startup. */
@Singleton
@Suppress("TooManyFunctions") // two cohesive faces (follows and delivery) in one seam.
class NotificationRepositoryImpl @Inject constructor(
    private val store: NotificationStore,
    private val coordinator: NotificationCoordinator,
    private val settings: NotificationSettingsStore,
    private val follows: NotificationFollowDao,
    private val clock: Clock,
) : NotificationRepository {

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
        follows.upsert(media.toFollowEntity(nowMillis()).copy(createdAt = existing?.createdAt ?: nowMillis()))
        return true
    }

    override suspend fun toggleSubscription(media: MediaSummary): Boolean =
        setSubscribed(media, follows.get(media.mediaId, media.mediaType) == null)

    override suspend fun unfollow(mediaId: Long, mediaType: String) =
        follows.remove(mediaId, mediaType)

    override suspend fun updatePreferences(preferences: NotificationPreferences) =
        settings.update(preferences)

    override suspend fun pendingForDelivery(): List<PendingNotification> =
        store.pending().map { store.assignAndroidId(it) }

    override suspend fun claim(ids: List<Long>, at: Long): List<Long> = store.claim(ids, at)

    override suspend fun markDelivered(
        ids: List<Long>,
        androidId: Int?,
        channel: String,
        at: Long,
    ) = store.markDelivered(ids, androidId, channel, at)

    override suspend fun markFailed(ids: List<Long>, at: Long, error: String) =
        store.markFailed(ids, at, error)

    override suspend fun scan(force: Boolean): NotificationScanSummary {
        val subscriptions = follows.all().map { it.toDomain() }
        return coordinator.scan(subscriptions)
    }

    override suspend fun createTestEvent(): NotificationEvent = store.createTestEvent(nowMillis())

    override suspend fun cancelEvent(id: Long) = store.cancelEvent(id)

    override suspend fun cancelInvalidEvents() {
        store.cancelInvalid()
        store.prune(nowMillis())
    }

    override suspend fun prune(at: Long) = store.prune(at)

    /** Preferences are read here so a disabled switch stops delivery even when a worker is late. */
    suspend fun preferencesNow(): NotificationPreferences = settings.preferences.first()

    override fun nowMillis(): Long = clock.millis()

    override fun zone(): ZoneId = clock.zone
}
