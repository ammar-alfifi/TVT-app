package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The notification inbox. [eventKey] is the permanent idempotency key: the engine may see the same
 * event on every scan, but the unique index admits it exactly once.
 */
@Entity(
    tableName = "notification_inbox",
    indices = [
        Index(value = ["eventKey"], unique = true),
        Index("createdAt"),
        Index("readAt"),
        Index("deliveredAt"),
    ],
)
data class NotificationInboxEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val eventKey: String,
    val kind: String,
    val title: String,
    val body: String,
    val mediaId: Long?,
    val mediaType: String?,
    val posterPath: String?,
    val priority: String,
    val createdAt: Long,
    val readAt: Long? = null,
    val snoozedUntil: Long? = null,
    val deliveredAt: Long? = null,
    val episodeId: Long? = null,
    val episodeTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val seasonTotal: Int? = null,
)

/** One show the user follows for release notifications. */
@Entity(
    tableName = "notification_subscriptions",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [Index("mediaType"), Index("nextAirAt")],
)
data class NotificationSubscriptionEntity(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
    val notifyEpisodes: Boolean = true,
    val notifyPremieres: Boolean = true,
    val notifyUpcoming: Boolean = true,
    /** False until the first successful scan records a baseline. */
    val primed: Boolean = false,
    val lastSeenSeason: Int? = null,
    val lastSeenEpisode: Int? = null,
    val nextAirAt: Long? = null,
)

/** Scan bookkeeping that is not tied to one subscription. */
@Entity(tableName = "notification_checkpoints")
data class NotificationCheckpointEntity(
    @PrimaryKey
    val key: String,
    val value: String,
    val updatedAt: Long,
)
