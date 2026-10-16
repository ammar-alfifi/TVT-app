package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.NotificationHistoryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationStateEntity
import kotlinx.coroutines.flow.Flow

/**
 * Notification log. The web keeps the same rows in `notification_history` and dedups by the
 * string id it generates per event; here that id is [NotificationHistoryEntity.dedupKey] with a
 * unique index, so a repeated event can never be logged twice even across processes.
 */
@Suppress("TooManyFunctions") // one accessor per log operation is the Room idiom.
@Dao
interface NotificationHistoryDao {

    @Query("SELECT * FROM notification_history ORDER BY receivedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = DEFAULT_LIMIT): Flow<List<NotificationHistoryEntity>>

    @Query("SELECT * FROM notification_history ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<NotificationHistoryEntity>>

    @Query(
        "SELECT COUNT(*) FROM notification_history WHERE isRead = 0 " +
            "AND (snoozedUntil IS NULL OR snoozedUntil <= :now)"
    )
    fun observeUnreadCount(now: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM notification_history")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notification_history WHERE dedupKey = :dedupKey")
    suspend fun countByDedupKey(dedupKey: String): Int

    /** Ids already logged, used to skip whole event families in one round-trip. */
    @Query("SELECT dedupKey FROM notification_history")
    suspend fun allDedupKeys(): List<String>

    /** The web's `hasRecentNotificationForMedia` cooldown probe. */
    @Query(
        """
        SELECT COUNT(*) FROM notification_history
        WHERE type = :type AND mediaId = :mediaId
        AND (:mediaType IS NULL OR mediaType = :mediaType)
        AND receivedAt >= :since
        """
    )
    suspend fun countRecentForMedia(
        type: String,
        mediaId: Long,
        mediaType: String?,
        since: Long,
    ): Int

    /** Returns the new row id so a posted system notification can deep-link back to it. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: NotificationHistoryEntity): Long

    @Query("SELECT COUNT(*) FROM notification_history WHERE receivedAt >= :since")
    suspend fun countSince(since: Long): Int

    @Query("UPDATE notification_history SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE notification_history SET snoozedUntil = :until WHERE id = :id")
    suspend fun snooze(id: Long, until: Long)

    @Query("UPDATE notification_history SET snoozedUntil = NULL WHERE id = :id")
    suspend fun clearSnooze(id: Long)

    @Query("UPDATE notification_history SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM notification_history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM notification_history")
    suspend fun deleteAll()

    @Query("DELETE FROM notification_history WHERE receivedAt < :cutoff")
    suspend fun pruneOlderThan(cutoff: Long)

    @Query("SELECT * FROM notification_history WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): NotificationHistoryEntity?

    companion object {
        const val DEFAULT_LIMIT = 200
    }
}

/**
 * Key/value bookkeeping for the checker (the web's ad-hoc `localStorage` keys such as
 * `passive_last_season_123`, `last_status_123` and `last_daily_discovery_date`).
 */
@Dao
interface NotificationStateDao {

    @Query("SELECT value FROM notification_state WHERE key = :key LIMIT 1")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entity: NotificationStateEntity)

    @Query("DELETE FROM notification_state WHERE key = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM notification_state")
    suspend fun all(): List<NotificationStateEntity>
}
