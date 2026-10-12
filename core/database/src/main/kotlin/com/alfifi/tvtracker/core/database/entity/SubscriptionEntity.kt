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
    val lastKnownSeasonCount: Int?,
    val lastKnownEpisodeCount: Int?,
    val createdAt: Long,
)

/** Notification history log (الوسيط بين الأنواع الثمانية والمستخدم). */
@Entity(
    tableName = "notification_history",
    indices = [Index("receivedAt"), Index("isRead")],
)
data class NotificationHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: String,
    val mediaId: Long?,
    val mediaType: String?,
    val title: String,
    val body: String,
    val receivedAt: Long,
    val isRead: Boolean,
)
