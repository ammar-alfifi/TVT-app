package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.NotificationCheckpointEntity
import com.alfifi.tvtracker.core.database.entity.NotificationInboxEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import kotlinx.coroutines.flow.Flow

/**
 * One `GROUP BY kind` bucket of unread inbox rows, as stored on disk. The domain layer maps the raw
 * [kind] to its notification category; several kinds can share one category.
 */
data class NotificationKindCount(
    val kind: String,
    val count: Int,
)

/** The inbox: one row per real-world event, deduplicated by [NotificationInboxEntity.eventKey]. */
@Suppress("TooManyFunctions") // one accessor per inbox operation is the Room idiom.
@Dao
interface NotificationInboxDao {

    @Query(
        """
        SELECT * FROM notification_inbox
        WHERE snoozedUntil IS NULL OR snoozedUntil <= :now
        ORDER BY createdAt DESC
        LIMIT :limit
        """,
    )
    fun observeInbox(now: Long, limit: Int): Flow<List<NotificationInboxEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM notification_inbox
        WHERE readAt IS NULL AND (snoozedUntil IS NULL OR snoozedUntil <= :now)
        """,
    )
    fun observeUnreadCount(now: Long): Flow<Int>

    /**
     * Unread rows per [kind], so the centre's tabs can show their own badge. Read rows and rows
     * whose snooze has not expired yet are not part of the count.
     */
    @Query(
        """
        SELECT kind, COUNT(*) AS count FROM notification_inbox
        WHERE readAt IS NULL AND (snoozedUntil IS NULL OR snoozedUntil <= :now)
        GROUP BY kind
        """,
    )
    fun observeUnreadCountsByKind(now: Long): Flow<List<NotificationKindCount>>

    /**
     * Title/body search over the visible inbox, newest first. [pattern] is a prepared `LIKE`
     * pattern: the caller escapes `%` and `_` and wraps the term in `%`, because a wildcard typed
     * by the user must be matched literally.
     */
    @Query(
        """
        SELECT * FROM notification_inbox
        WHERE (snoozedUntil IS NULL OR snoozedUntil <= :now)
        AND (title LIKE :pattern ESCAPE '\' OR body LIKE :pattern ESCAPE '\')
        ORDER BY createdAt DESC
        LIMIT :limit
        """,
    )
    fun search(pattern: String, now: Long, limit: Int): Flow<List<NotificationInboxEntity>>

    @Query(
        """
        SELECT * FROM notification_inbox
        WHERE deliveredAt IS NULL AND createdAt >= :since
        AND (snoozedUntil IS NULL OR snoozedUntil <= :now)
        ORDER BY createdAt ASC
        """,
    )
    suspend fun pendingForDelivery(since: Long, now: Long): List<NotificationInboxEntity>

    @Query("SELECT COUNT(*) FROM notification_inbox WHERE deliveredAt IS NOT NULL AND deliveredAt >= :since")
    suspend fun deliveredSince(since: Long): Int

    @Query("SELECT * FROM notification_inbox WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): NotificationInboxEntity?

    @Query("SELECT * FROM notification_inbox WHERE eventKey = :eventKey LIMIT 1")
    suspend fun findByEventKey(eventKey: String): NotificationInboxEntity?

    /** `-1` means the eventKey already exists; the caller simply skips it. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: NotificationInboxEntity): Long

    @Query("UPDATE notification_inbox SET readAt = :at WHERE id = :id AND readAt IS NULL")
    suspend fun markRead(id: Long, at: Long)

    @Query("UPDATE notification_inbox SET readAt = NULL WHERE id = :id")
    suspend fun markUnread(id: Long)

    @Query("UPDATE notification_inbox SET readAt = :at WHERE readAt IS NULL")
    suspend fun markAllRead(at: Long)

    @Query("UPDATE notification_inbox SET snoozedUntil = :until, readAt = NULL WHERE id = :id")
    suspend fun snooze(id: Long, until: Long)

    @Query("UPDATE notification_inbox SET deliveredAt = :at WHERE id IN (:ids)")
    suspend fun markDelivered(ids: List<Long>, at: Long)

    @Query("DELETE FROM notification_inbox WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM notification_inbox")
    suspend fun deleteAll()

    @Query("DELETE FROM notification_inbox WHERE createdAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

/** The subscription ledger; the details-screen bell writes here. */
@Dao
interface NotificationSubscriptionDao {

    @Query("SELECT * FROM notification_subscriptions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NotificationSubscriptionEntity>>

    @Query("SELECT * FROM notification_subscriptions ORDER BY createdAt DESC")
    suspend fun all(): List<NotificationSubscriptionEntity>

    @Query(
        """
        SELECT * FROM notification_subscriptions
        WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1
        """,
    )
    suspend fun get(mediaId: Long, mediaType: String): NotificationSubscriptionEntity?

    @Query(
        """
        SELECT * FROM notification_subscriptions
        WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1
        """,
    )
    fun observeForMedia(mediaId: Long, mediaType: String): Flow<NotificationSubscriptionEntity?>

    @Query("SELECT COUNT(*) FROM notification_subscriptions")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun upsert(entity: NotificationSubscriptionEntity)

    /**
     * Silences every alert family for one followed title in a single write, so the switch can never
     * leave the three flags disagreeing. Unfollowing is [remove]; the row itself stays here.
     */
    @Query(
        """
        UPDATE notification_subscriptions
        SET notifyEpisodes = :enabled, notifyPremieres = :enabled, notifyUpcoming = :enabled
        WHERE mediaId = :mediaId AND mediaType = :mediaType
        """,
    )
    suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean)

    @Query("DELETE FROM notification_subscriptions WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun remove(mediaId: Long, mediaType: String)
}

/** Small key/value store for the scanner's cursors (badges, digest, backlog, last scan). */
@Dao
interface NotificationCheckpointDao {

    @Query("SELECT value FROM notification_checkpoints WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entity: NotificationCheckpointEntity)

    @Query("DELETE FROM notification_checkpoints WHERE `key` = :key")
    suspend fun delete(key: String)
}
