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
import kotlinx.coroutines.flow.Flow

/** One event with this device's delivery row. There is no inbox state: Trakt has none. */
data class NotificationEventRow(
    val eventId: Long,
    val eventKey: String,
    val kind: String,
    val mediaId: Long,
    val mediaType: String,
    val payload: String,
    val occurredAt: Long,
    val detectedAt: Long,
    val status: String,
    val deliveryStatus: String,
    val androidId: Int?,
    val channel: String?,
)

/** Events and the delivery ledger. One event, one row, one Android id. */
@Suppress("TooManyFunctions") // one accessor per storage operation is the Room idiom.
@Dao
interface NotificationStoreDao {

    @Query(
        """
        SELECT e.id AS eventId, e.eventKey, e.kind, e.mediaId, e.mediaType, e.payload, e.occurredAt,
               e.detectedAt, e.status, d.status AS deliveryStatus, d.androidId, d.channel
        FROM notification_events e
        INNER JOIN notification_deliveries d ON d.eventId = e.id
        WHERE e.status = 'ACTIVE' AND d.status IN ('PENDING', 'FAILED')
        ORDER BY e.occurredAt ASC, e.id ASC
        """,
    )
    suspend fun pending(): List<NotificationEventRow>

    @Query("SELECT COUNT(*) FROM notification_deliveries WHERE status = 'POSTED' AND postedAt >= :since")
    suspend fun postedSince(since: Long): Int

    @Query("SELECT status FROM notification_deliveries WHERE eventId = :id LIMIT 1")
    suspend fun deliveryStatus(id: Long): String?

    @Query("SELECT * FROM notification_events WHERE id = :id LIMIT 1")
    suspend fun event(id: Long): NotificationEventEntity?

    @Query("SELECT * FROM notification_events WHERE eventKey = :key LIMIT 1")
    suspend fun eventByKey(key: String): NotificationEventEntity?

    /** `-1` means the identity already exists; the caller skips it and its delivery row. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: NotificationEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDelivery(delivery: NotificationDeliveryEntity): Long

    @Query("UPDATE notification_events SET status = :status WHERE eventKey = :key")
    suspend fun setEventStatus(key: String, status: String)

    @Query("UPDATE notification_events SET payload = :payload, occurredAt = :occurredAt WHERE eventKey = :key")
    suspend fun updateEvent(key: String, payload: String, occurredAt: Long)

    @Query("SELECT COUNT(*) > 0 FROM notification_deliveries WHERE androidId = :id")
    suspend fun androidIdUsed(id: Int): Boolean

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

    /**
     * Allocates the Android id only while the row still has none: the row count is the verdict,
     * so a racing allocator that loses keeps the winner's id instead of overwriting it with a
     * second number nobody else knows (which posted the same event twice under two ids).
     */
    @Query("UPDATE notification_deliveries SET androidId = :androidId WHERE eventId = :id AND androidId IS NULL")
    suspend fun assignAndroidId(id: Long, androidId: Int): Int

    /** The delivery row's allocated Android id, or null while none was allocated. */
    @Query("SELECT androidId FROM notification_deliveries WHERE eventId = :id")
    suspend fun androidIdOf(id: Long): Int?

    @Query(
        "UPDATE notification_deliveries SET status = 'POSTED', postedAt = :at, " +
            "androidId = :androidId, channel = :channel, error = NULL WHERE eventId = :id",
    )
    suspend fun markPosted(id: Long, androidId: Int, channel: String, at: Long)

    @Query(
        "UPDATE notification_deliveries SET status = 'POSTED', postedAt = :at, androidId = NULL, " +
            "channel = :channel, error = NULL WHERE eventId = :id",
    )
    suspend fun markPostedGrouped(id: Long, channel: String, at: Long)

    @Query(
        "UPDATE notification_deliveries SET status = 'FAILED', error = :error, " +
            "lastAttemptAt = :at WHERE eventId IN (:ids)",
    )
    suspend fun markFailed(ids: List<Long>, at: Long, error: String)

    /**
     * A release that no longer applies (watched, unfollowed, moved) leaves the tray for good.
     * Every kind with a target is judged against the follows — a movie premiere the user
     * stopped following must not post either. The synthetic TEST event (mediaId 0, no follow
     * can ever match) is the only exemption.
     */
    @Query(
        """
        UPDATE notification_events SET status = 'CANCELLED'
        WHERE status = 'ACTIVE' AND id IN (
          SELECT e.id FROM notification_events e
          INNER JOIN notification_deliveries d ON d.eventId = e.id
          WHERE d.status IN ('PENDING', 'FAILED') AND e.kind != 'test'
            AND NOT EXISTS (SELECT 1 FROM notification_follows f WHERE f.mediaId = e.mediaId AND f.mediaType = e.mediaType)
        )
        """,
    )
    suspend fun cancelUnfollowed(): Int

    @Query("UPDATE notification_events SET status = 'CANCELLED' WHERE id = :id AND status = 'ACTIVE'")
    suspend fun cancelEvent(id: Long)

    @Query("SELECT id FROM notification_events WHERE status != 'ACTIVE' AND detectedAt < :cutoff")
    suspend fun cancelledBefore(cutoff: Long): List<Long>

    @Query(
        """
        SELECT e.id FROM notification_events e
        INNER JOIN notification_deliveries d ON d.eventId = e.id
        WHERE d.status = 'POSTED' AND d.postedAt < :cutoff
        """,
    )
    suspend fun postedBefore(cutoff: Long): List<Long>

    @Query("DELETE FROM notification_events WHERE id IN (:ids)")
    suspend fun deleteEvents(ids: List<Long>)

    @Query("DELETE FROM notification_deliveries WHERE eventId IN (:ids)")
    suspend fun deleteDeliveries(ids: List<Long>)
}

/**
 * One title the notification scan follows because the user watched it: a movie or a series
 * carrying the watched flag, a series with any watched episode. [createdAt] is the watch stamp
 * the row already has, kept only so the value sorts and reads like a follow always did.
 */
data class WatchedFollowRow(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
)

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

    @Query("DELETE FROM notification_follows WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun remove(mediaId: Long, mediaType: String)

    /**
     * The titles the scan follows, derived from the watch log in one statement: every title
     * carrying the watched flag, plus every series with at least one watched episode — the
     * same «watched series» union `UserMediaDao.WATCHED_SERIES_IDS` counts with, widened to the
     * naming columns the detector falls back on. A series known only through its episodes has
     * no `user_media` row yet, so the join is a LEFT one and its title stays empty until the
     * snapshot source answers; the detector reads the name from TMDB either way.
     */
    @Query(WATCHED_FOLLOWS_SQL)
    fun observeWatchedFollows(): Flow<List<WatchedFollowRow>>

    @Query(WATCHED_FOLLOWS_SQL)
    suspend fun watchedFollows(): List<WatchedFollowRow>

    companion object {
        const val WATCHED_FOLLOWS_SQL: String =
            "SELECT mediaId, mediaType, title, posterPath, " +
                "COALESCE(watchedAt, updatedAt, 0) AS createdAt " +
                "FROM user_media WHERE isWatched = 1 " +
                "UNION " +
                "SELECT e.showId AS mediaId, 'tv' AS mediaType, COALESCE(um.title, '') AS title, " +
                "um.posterPath, COALESCE(um.watchedAt, um.updatedAt, 0) AS createdAt " +
                "FROM episodes e " +
                "LEFT JOIN user_media um ON um.mediaId = e.showId AND um.mediaType = 'tv' " +
                "WHERE e.isWatched = 1"
    }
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
