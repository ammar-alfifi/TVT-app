package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import kotlinx.coroutines.flow.Flow

/**
 * The notification centre: the log, the subscription ledger, the per-type settings and the
 * one-shot engine run.
 *
 * The web splits these across `localStorage` keys (`notification_history`,
 * `notification_subscriptions`, `notification_settings`); here they are Room/DataStore flows so a
 * write anywhere in the app (subscribing, favouriting a person, rating a title) is visible to the
 * next check immediately.
 */
@Suppress("TooManyFunctions") // the notification centre surface: log, subscriptions, settings, engine.
interface NotificationRepository {

    /** The log, newest first. */
    fun observeHistory(limit: Int = HISTORY_LIMIT): Flow<List<AppNotification>>

    fun observeUnreadCount(): Flow<Int>

    fun observeSettings(): Flow<NotificationSettings>

    fun observeSubscriptions(): Flow<List<NotificationSubscription>>

    /** Subscription state of one title (drives the details-screen bell). */
    fun observeSubscription(mediaId: Long, mediaType: String): Flow<NotificationSubscription?>

    /** Subscribes or unsubscribes [media]; returns the resulting state. */
    suspend fun setSubscribed(
        media: MediaSummary,
        subscribed: Boolean,
        seasonCount: Int? = null,
    ): Boolean

    /** Flips the subscription of [media]; returns the resulting state. */
    suspend fun toggleSubscription(media: MediaSummary, seasonCount: Int? = null): Boolean

    suspend fun updateSettings(settings: NotificationSettings)

    /**
     * Runs the whole engine once (subscriptions, favourite people, trending, recommendations,
     * daily discovery, passive-watched) and returns the notifications it newly logged, so the
     * caller can post them to the system.
     *
     * Honours the configured interval unless [force] is set ("check now" forces; a scheduled run
     * does not, so a too-early wake-up is a no-op).
     */
    suspend fun checkNow(force: Boolean = false): List<AppNotification>

    suspend fun markRead(id: Long)

    /** Hides the row until [until] ("ذكّرني لاحقًا", MODIFICATIONS §7.4). */
    suspend fun snooze(id: Long, until: Long)

    suspend fun markAllRead()

    suspend fun delete(id: Long)

    suspend fun clearHistory()

    /** Drops log entries older than [maxAgeDays] (the web prunes at 30 days). */
    suspend fun pruneOlderThan(maxAgeDays: Int = HISTORY_MAX_AGE_DAYS)

    companion object {
        const val HISTORY_LIMIT = 200
        const val HISTORY_MAX_AGE_DAYS = 30
    }
}
