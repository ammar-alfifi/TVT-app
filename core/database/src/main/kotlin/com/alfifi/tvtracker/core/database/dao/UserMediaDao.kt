package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import kotlinx.coroutines.flow.Flow

/** Source of truth for the user's tracking decisions (rating/watchlist/like). */
@Dao
interface UserMediaDao {

    @Query(
        """
        SELECT * FROM user_media
        WHERE mediaType = :mediaType ORDER BY updatedAt DESC
        """
    )
    fun observeByType(mediaType: String): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isInWatchlist = 1 AND mediaType = :mediaType ORDER BY updatedAt DESC")
    fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE userRating IS NOT NULL ORDER BY updatedAt DESC")
    fun observeRated(): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity?

    @Query(
        """
        SELECT * FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1
        """
    )
    fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?>

    @Upsert
    suspend fun upsert(entity: UserMediaEntity)

    @Query("DELETE FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun delete(mediaId: Long, mediaType: String)

    @Query(
        """
        SELECT COUNT(*) FROM user_media WHERE userRating IS NOT NULL
        """
    )
    fun observeRatedCount(): Flow<Int>

    @Transaction
    suspend fun toggleWatchlist(entity: UserMediaEntity) {
        // Upsert path managed by upsert(); kept inline for strictness later.
        upsert(entity.copy(isInWatchlist = !entity.isInWatchlist))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplace(entity: UserMediaEntity)
}
