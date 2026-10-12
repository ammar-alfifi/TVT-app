package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.MediaSnapshotEntity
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

/** Local snapshot of media metadata needed to render UI without network. */
@Dao
interface MediaSnapshotDao {

    @Query("SELECT * FROM media_snapshot WHERE mediaType = :mediaType ORDER BY fetchedAt DESC")
    fun observeByType(mediaType: String): Flow<List<MediaSnapshotEntity>>

    @Query("SELECT * FROM media_snapshot WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun get(mediaId: Long, mediaType: String): MediaSnapshotEntity?

    @Query("SELECT * FROM media_snapshot WHERE mediaType = :mediaType ORDER BY fetchedAt DESC LIMIT :limit")
    suspend fun listByType(mediaType: String, limit: Int = 60): List<MediaSnapshotEntity>

    @Upsert
    suspend fun upsertAll(snapshots: List<MediaSnapshotEntity>)

    @Query("SELECT COUNT(*) FROM media_snapshot")
    fun observeCount(): Flow<Int>
}

/** Cursor/next-page store for RemoteMediator (introduced fully in Stage 2). */
@Dao
interface RemoteKeyDao {

    @Query("SELECT * FROM remote_keys WHERE label = :label LIMIT 1")
    suspend fun get(label: String): RemoteKeyEntity?

    @Upsert
    suspend fun put(entity: RemoteKeyEntity)
}
