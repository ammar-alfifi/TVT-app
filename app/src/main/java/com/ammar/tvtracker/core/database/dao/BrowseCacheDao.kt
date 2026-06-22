package com.ammar.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.ammar.tvtracker.core.database.entity.BrowseCacheEntity

@Dao
interface BrowseCacheDao {
    @Query("SELECT * FROM browse_cache WHERE `key` = :key")
    suspend fun get(key: String): BrowseCacheEntity?

    @Upsert
    suspend fun put(entry: BrowseCacheEntity)

    @Query("DELETE FROM browse_cache WHERE timestamp < :olderThan")
    suspend fun deleteExpired(olderThan: Long)

    @Query("DELETE FROM browse_cache")
    suspend fun deleteAll()

    @Query("SELECT * FROM browse_cache")
    suspend fun getAll(): List<BrowseCacheEntity>
}
