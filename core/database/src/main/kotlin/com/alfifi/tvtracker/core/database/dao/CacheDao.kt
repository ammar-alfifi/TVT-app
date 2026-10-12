package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import kotlinx.coroutines.flow.Flow

/** Payload cache for the proxy endpoints (counterpart of the web's IndexedDB apiCache). */
@Dao
interface ApiCacheDao {

    @Query("SELECT * FROM api_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): ApiCacheEntity?

    @Query("SELECT * FROM api_cache WHERE cacheKey = :cacheKey LIMIT 1")
    fun observe(cacheKey: String): Flow<ApiCacheEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: ApiCacheEntity)

    @Query("DELETE FROM api_cache WHERE expiresAt < :now")
    suspend fun purgeExpired(now: Long): Int

    @Query("DELETE FROM api_cache")
    suspend fun clear()
}

/** Cursor/next-page store for RemoteMediator (introduced fully in Stage 2). */
@Dao
interface RemoteKeyDao {

    @Query("SELECT * FROM remote_keys WHERE label = :label LIMIT 1")
    suspend fun get(label: String): RemoteKeyEntity?

    @Upsert
    suspend fun put(entity: RemoteKeyEntity)

    @Query("DELETE FROM remote_keys WHERE label = :label")
    suspend fun clear(label: String)
}
