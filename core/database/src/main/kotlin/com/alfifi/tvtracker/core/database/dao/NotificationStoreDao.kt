package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.NotificationInboxStateEntity
import com.alfifi.tvtracker.core.database.entity.NotificationOutboxEntity
import kotlinx.coroutines.flow.Flow

/** The joined row every surface reads: event + local state + this device's delivery state. */
data class NotificationInboxRow(
    val eventId: Long,
    val eventKey: String,
    val kind: String,
    val targetType: String,
    val targetId: String?,
    val mediaType: String?,
    val payload: String,
    val legacyTitle: String?,
    val legacyBody: String?,
    val occurredAt: Long,
    val status: String,
    val readAt: Long?,
    val snoozedUntil: Long?,
    val deliveryStatus: String?,
    val androidId: Int?,
    val postedAt: Long?,
)

data class NotificationKindCount(val kind: String, val count: Int)

/** Events, inbox state and delivery ledger. One event, one row, one Android id. */
@Suppress("TooManyFunctions") // one accessor per storage operation is the Room idiom.
@Dao
interface NotificationStoreDao {

    @Query(
        """
        SELECT e.id AS eventId, e.eventKey, e.kind, e.targetType, e.targetId, e.mediaType, e.payload, e.legacyTitle, e.legacyBody, e.occurredAt, e.status,
               s.readAt, s.snoozedUntil, d.status AS deliveryStatus, d.androidId, d.postedAt
        FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        LEFT JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.status = 'ACTIVE' AND (s.deletedAt IS NULL)
          AND (s.snoozedUntil IS NULL OR s.snoozedUntil <= :now)
        ORDER BY e.occurredAt DESC, e.id DESC LIMIT :limit
        """,
    )
    fun observeInbox(now: Long, limit: Int): Flow<List<NotificationInboxRow>>

    @Query(
        """
        SELECT COUNT(*) FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        WHERE e.status = 'ACTIVE' AND s.readAt IS NULL AND s.deletedAt IS NULL
          AND (s.snoozedUntil IS NULL OR s.snoozedUntil <= :now)
        """,
    )
    fun observeUnreadCount(now: Long): Flow<Int>

    @Query(
        """
        SELECT e.kind AS kind, COUNT(*) AS count FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        WHERE e.status = 'ACTIVE' AND s.readAt IS NULL AND s.deletedAt IS NULL
          AND (s.snoozedUntil IS NULL OR s.snoozedUntil <= :now)
        GROUP BY e.kind
        """,
    )
    fun observeUnreadCounts(now: Long): Flow<List<NotificationKindCount>>

    @Query(
        """
        SELECT e.id AS eventId, e.eventKey, e.kind, e.targetType, e.targetId, e.mediaType, e.payload, e.legacyTitle, e.legacyBody, e.occurredAt, e.status,
               s.readAt, s.snoozedUntil, d.status AS deliveryStatus, d.androidId, d.postedAt
        FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        LEFT JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.status = 'ACTIVE' AND s.deletedAt IS NULL
          AND (s.snoozedUntil IS NULL OR s.snoozedUntil <= :now)
          AND (e.searchText LIKE :pattern ESCAPE '\')
        ORDER BY e.occurredAt DESC, e.id DESC LIMIT :limit
        """,
    )
    fun search(pattern: String, now: Long, limit: Int): Flow<List<NotificationInboxRow>>

    @Query(
        """
        SELECT e.id AS eventId, e.eventKey, e.kind, e.targetType, e.targetId, e.mediaType, e.payload, e.legacyTitle, e.legacyBody, e.occurredAt, e.status,
               s.readAt, s.snoozedUntil, d.status AS deliveryStatus, d.androidId, d.postedAt
        FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        LEFT JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.status = 'ACTIVE' AND s.deletedAt IS NULL
          AND d.status IN ('PENDING', 'FAILED')
          AND (s.snoozedUntil IS NULL OR s.snoozedUntil <= :now)
        ORDER BY e.occurredAt ASC, e.id ASC
        """,
    )
    suspend fun pendingForDelivery(now: Long): List<NotificationInboxRow>

    @Query(
        "SELECT COUNT(*) FROM notification_deliveries WHERE status = 'POSTED' AND postedAt >= :since",
    )
    suspend fun deliveredSince(since: Long): Int

    @Query("SELECT * FROM notification_deliveries WHERE eventId = :id LIMIT 1")
    suspend fun delivery(id: Long): NotificationDeliveryEntity?

    @Query(
        """
        SELECT eventId FROM notification_deliveries WHERE eventId IN (:ids)
          AND lastAttemptAt = :at AND status IN ('PENDING', 'FAILED')
        """,
    )
    suspend fun pendingIds(ids: List<Long>, at: Long): List<Long>

    @Query("SELECT * FROM notification_events WHERE id = :id LIMIT 1")
    suspend fun event(id: Long): NotificationEventEntity?

    @Query("SELECT * FROM notification_events WHERE eventKey = :key LIMIT 1")
    suspend fun eventByKey(key: String): NotificationEventEntity?

    @Query(
        """
        SELECT e.id AS eventId, e.eventKey, e.kind, e.targetType, e.targetId, e.mediaType, e.payload, e.legacyTitle, e.legacyBody, e.occurredAt, e.status,
               s.readAt, s.snoozedUntil, d.status AS deliveryStatus, d.androidId, d.postedAt
        FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        LEFT JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.id = :id LIMIT 1
        """,
    )
    suspend fun inboxRow(id: Long): NotificationInboxRow?

    /** `-1` means the identity already exists; the caller skips it and its delivery row. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: NotificationEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInboxState(state: NotificationInboxStateEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDelivery(delivery: NotificationDeliveryEntity)

    @Query("UPDATE notification_events SET status = :status WHERE eventKey = :key")
    suspend fun setEventStatus(key: String, status: String)

    @Query("UPDATE notification_events SET payload = :payload WHERE eventKey = :key")
    suspend fun updatePayload(key: String, payload: String)

    @Query("SELECT COUNT(*) > 0 FROM notification_deliveries WHERE androidId = :id")
    suspend fun androidIdUsed(id: Int): Boolean

    @Query("SELECT * FROM notification_events WHERE status = 'ACTIVE' AND kind IN (:kinds)")
    suspend fun activeEvents(kinds: List<String>): List<NotificationEventEntity>

    @Query("UPDATE notification_inbox_state SET readAt = :at WHERE eventId = :id AND readAt IS NULL")
    suspend fun markRead(id: Long, at: Long)

    @Query("UPDATE notification_inbox_state SET readAt = NULL WHERE eventId = :id")
    suspend fun markUnread(id: Long)

    @Query("UPDATE notification_inbox_state SET readAt = :at WHERE readAt IS NULL")
    suspend fun markAllRead(at: Long)

    @Query("UPDATE notification_inbox_state SET snoozedUntil = :until WHERE eventId = :id")
    suspend fun snooze(id: Long, until: Long)

    @Query("UPDATE notification_inbox_state SET deletedAt = :at WHERE eventId = :id")
    suspend fun softDelete(id: Long, at: Long)

    @Query("UPDATE notification_inbox_state SET deletedAt = NULL WHERE eventId = :id")
    suspend fun restore(id: Long)

    @Query("UPDATE notification_inbox_state SET deletedAt = :at WHERE deletedAt IS NULL")
    suspend fun softDeleteAll(at: Long)

    @Query("UPDATE notification_inbox_state SET deletedAt = NULL WHERE deletedAt IS NOT NULL")
    suspend fun restoreAll()

    /**
     * Lease-based atomic claim: two workers cannot both take the same event, and a worker that dies
     * before publishing leaves a lease that expires instead of losing the event forever.
     */
    @Query(
        """
        UPDATE notification_deliveries SET lastAttemptAt = :at
        WHERE eventId IN (:ids) AND status IN ('PENDING', 'FAILED')
          AND (lastAttemptAt IS NULL OR lastAttemptAt < :lease)
        """,
    )
    suspend fun claim(ids: List<Long>, at: Long, lease: Long): Int

    @Query("UPDATE notification_deliveries SET androidId = :androidId WHERE eventId = :id")
    suspend fun assignAndroidId(id: Long, androidId: Int)

    @Query(
        "UPDATE notification_deliveries SET status = 'POSTED', postedAt = :at, " +
            "androidId = :androidId, channel = :channel, error = NULL WHERE eventId = :id",
    )
    suspend fun markPosted(id: Long, androidId: Int, channel: String, at: Long)

    @Query(
        "UPDATE notification_deliveries SET status = 'PENDING', error = :error, " +
            "lastAttemptAt = :at WHERE eventId IN (:ids)",
    )
    suspend fun markFailed(ids: List<Long>, at: Long, error: String)

    @Query("UPDATE notification_deliveries SET status = 'DISMISSED' WHERE eventId = :id")
    suspend fun markDismissed(id: Long)

    @Query(
        "SELECT id FROM notification_events WHERE status != 'ACTIVE' AND id < :cutoff",
    )
    suspend fun cancelledBefore(cutoff: Long): List<Long>

    @Query(
        """
        SELECT e.id FROM notification_events e
        LEFT JOIN notification_inbox_state s ON s.eventId = e.id
        LEFT JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.status = 'ACTIVE' AND s.readAt IS NOT NULL AND d.status = 'POSTED'
          AND d.postedAt < :cutoff
        """,
    )
    suspend fun retainedBefore(cutoff: Long): List<Long>

    @Query("DELETE FROM notification_events WHERE id IN (:ids)")
    suspend fun deleteEvents(ids: List<Long>)

    @Query("DELETE FROM notification_inbox_state WHERE eventId IN (:ids)")
    suspend fun deleteInboxStates(ids: List<Long>)

    @Query("DELETE FROM notification_deliveries WHERE eventId IN (:ids)")
    suspend fun deleteDeliveries(ids: List<Long>)
}

/** Follows are user intent and copyable; cursors and delivery choices are not. */
@Dao
interface NotificationFollowDao {

    @Query("SELECT * FROM notification_follows ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NotificationFollowEntity>>

    @Query("SELECT * FROM notification_follows ORDER BY createdAt DESC")
    suspend fun all(): List<NotificationFollowEntity>

    @Query("SELECT COUNT(*) FROM notification_follows")
    fun observeCount(): Flow<Int>

    @Query(
        "SELECT * FROM notification_follows WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1",
    )
    suspend fun get(mediaId: Long, mediaType: String): NotificationFollowEntity?

    @Query(
        "SELECT * FROM notification_follows WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1",
    )
    fun observeForMedia(mediaId: Long, mediaType: String): Flow<NotificationFollowEntity?>

    @Upsert
    suspend fun upsert(entity: NotificationFollowEntity)

    @Query(
        """
        UPDATE notification_follows
        SET notifyEpisodes = :enabled, notifyPremieres = :enabled, notifyUpcoming = :enabled
        WHERE mediaId = :mediaId AND mediaType = :mediaType
        """,
    )
    suspend fun setFollowEnabled(mediaId: Long, mediaType: String, enabled: Boolean)

    @Query("DELETE FROM notification_follows WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun remove(mediaId: Long, mediaType: String)
}

@Dao
interface NotificationCursorDao {

    @Query("SELECT * FROM notification_cursors WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): NotificationCursorEntity?

    @Query("SELECT * FROM notification_cursors")
    suspend fun allCursors(): List<NotificationCursorEntity>

    @Upsert
    suspend fun put(entity: NotificationCursorEntity)

    @Query("DELETE FROM notification_cursors WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface NotificationOutboxDao {

    @Query("SELECT * FROM notification_outbox WHERE processedAt IS NULL ORDER BY createdAt ASC")
    suspend fun pending(): List<NotificationOutboxEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: NotificationOutboxEntity): Long

    @Query("UPDATE notification_outbox SET processedAt = :at WHERE `key` = :key")
    suspend fun markProcessed(key: String, at: Long)
}
