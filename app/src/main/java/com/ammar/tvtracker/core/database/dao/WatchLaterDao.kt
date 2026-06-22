package com.ammar.tvtracker.core.database.dao

import androidx.room.*
import com.ammar.tvtracker.core.database.entity.WatchLaterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchLaterDao {
    @Query("SELECT * FROM watch_later ORDER BY added_at DESC")
    fun getAll(): Flow<List<WatchLaterEntity>>

    @Query("SELECT * FROM watch_later WHERE media_type = :type ORDER BY added_at DESC")
    fun getByType(type: String): Flow<List<WatchLaterEntity>>

    @Query("SELECT * FROM watch_later WHERE media_id = :mediaId AND media_type = :mediaType LIMIT 1")
    suspend fun get(mediaId: Int, mediaType: String): WatchLaterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: WatchLaterEntity): Long

    @Query("DELETE FROM watch_later WHERE media_id = :mediaId AND media_type = :mediaType")
    suspend fun delete(mediaId: Int, mediaType: String)

    @Query("SELECT COUNT(*) FROM watch_later")
    fun count(): Flow<Int>

    @Query("SELECT COUNT(*) FROM watch_later WHERE media_type = :type")
    suspend fun countByType(type: String): Int

    @Query("UPDATE watch_later SET poster_path = :posterPath, title = :title WHERE id = :id")
    suspend fun update(id: Long, posterPath: String?, title: String)
}
