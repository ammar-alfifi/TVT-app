package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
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

/**
 * Offline-first details cache (title aggregate + season payloads). The row is always readable;
 * only [DetailCacheEntity.fetchedAt] gates background refreshes.
 */
@Dao
interface DetailCacheDao {

    @Query("SELECT * FROM detail_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): DetailCacheEntity?

    @Query("SELECT * FROM detail_cache WHERE cacheKey = :cacheKey LIMIT 1")
    fun observe(cacheKey: String): Flow<DetailCacheEntity?>

    @Upsert
    suspend fun put(entity: DetailCacheEntity)

    /** Title aggregates only, for the profile "top people" aggregation (MODIFICATIONS §6). */
    @Query("SELECT * FROM detail_cache WHERE cacheKey LIKE 'details|%'")
    suspend fun allDetails(): List<DetailCacheEntity>

    /**
     * Season payloads only. Their episodes carry the real runtime, which the profile needs to count
     * watched episodes when the series row has none (web import, bulk completion).
     */
    @Query("SELECT * FROM detail_cache WHERE cacheKey LIKE 'season|%'")
    suspend fun allSeasons(): List<DetailCacheEntity>

    @Query("DELETE FROM detail_cache WHERE cacheKey = :cacheKey")
    suspend fun delete(cacheKey: String)

    @Query("DELETE FROM detail_cache")
    suspend fun clear()
}
