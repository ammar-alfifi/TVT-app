package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Subscription to updates on a media item (الموسم/الحلقات الجديدة إلخ.). */
@Entity(
    tableName = "subscriptions",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [Index("mediaType")],
)
data class SubscriptionEntity(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    /** The web's `last_known_season`: highest season the user has already been told about. */
    val lastKnownSeason: Int?,
    /** The web's `last_known_episode`: an episode **code** (`S2E3`), not a count. */
    val lastKnownEpisode: String?,
    /** The web's `last_announced_season`: guards the "season announced" variant. */
    val lastAnnouncedSeason: Int?,
    val notifyNewSeason: Boolean = true,
    val notifyNewEpisodes: Boolean = true,
    val createdAt: Long,
)

/** Notification history log (الوسيط بين الأنواع الثمانية والمستخدم). */
@Entity(
    tableName = "notification_history",
    indices = [
        Index("receivedAt"),
        Index("isRead"),
        Index(value = ["dedupKey"], unique = true),
        Index(value = ["type", "mediaId", "receivedAt"]),
    ],
)
data class NotificationHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Stable web-style identity (`new_episodes_123_S2E3`) — the permanent dedup key. */
    val dedupKey: String,
    val type: String,
    val mediaId: Long?,
    val mediaType: String?,
    val title: String,
    val body: String,
    val posterPath: String?,
    val priority: String = "normal",
    val receivedAt: Long,
    val isRead: Boolean = false,
    /** Epoch millis the row stays hidden until ("ذكّرني لاحقًا", MODIFICATIONS §7.4). */
    val snoozedUntil: Long? = null,
)

/**
 * Checker bookkeeping that the web keeps as loose `localStorage` keys
 * (`passive_last_season_*`, `last_status_*`, `last_daily_discovery_date`, …).
 */
@Entity(tableName = "notification_state")
data class NotificationStateEntity(
    @PrimaryKey
    val key: String,
    val value: String,
    val updatedAt: Long,
)
