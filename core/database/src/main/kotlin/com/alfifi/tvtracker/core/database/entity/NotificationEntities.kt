package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One semantic release event. The payload is a versioned, language-free JSON value. */
@Entity(
    tableName = "notification_events",
    indices = [
        Index(value = ["eventKey"], unique = true),
        Index("occurredAt"),
        Index("status"),
    ],
)
data class NotificationEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val eventKey: String,
    val kind: String,
    val mediaId: Long,
    val mediaType: String,
    val payloadVersion: Int = 1,
    val payload: String,
    val occurredAt: Long,
    val detectedAt: Long,
    val status: String = "ACTIVE",
)

/** This device's attempt ledger; [androidId] is allocated once and never reused. */
@Entity(
    tableName = "notification_deliveries",
    primaryKeys = ["eventId"],
    indices = [Index(value = ["androidId"], unique = true)],
)
data class NotificationDeliveryEntity(
    val eventId: Long,
    val status: String = "PENDING",
    val androidId: Int? = null,
    val channel: String? = null,
    val postedAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val error: String? = null,
)

/**
 * Web-compatible follow ledger. The web fields survive byte-for-byte; the device's checkpoints
 * live in `notification_cursors` and are never imported as proof of a successful local scan.
 */
@Entity(
    tableName = "notification_follows",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [Index("mediaType"), Index("nextAirAt")],
)
data class NotificationFollowEntity(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
    val notifyEpisodes: Boolean = true,
    val notifyPremieres: Boolean = true,
    val notifyUpcoming: Boolean = true,
    val primed: Boolean = false,
    val lastSeenSeason: Int? = null,
    val lastSeenEpisode: Int? = null,
    val nextAirAt: Long? = null,
)

/** Per-source baselines and checkpoints. A cursor can be explicitly unprimed. */
@Entity(tableName = "notification_cursors")
data class NotificationCursorEntity(
    @PrimaryKey
    val key: String,
    val value: String,
    val updatedAt: Long,
    val primed: Boolean = true,
)
