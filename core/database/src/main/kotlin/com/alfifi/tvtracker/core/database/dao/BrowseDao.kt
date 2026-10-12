package com.alfifi.tvtracker.core.database.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import kotlinx.coroutines.flow.Flow

/** Offline paging store for browse feeds, one row set per query [label]. */
@Dao
interface BrowseDao {

    @Query("SELECT * FROM browse_items WHERE label = :label ORDER BY orderIndex ASC")
    fun pagingSource(label: String): PagingSource<Int, BrowseItemEntity>

    @Query("SELECT COUNT(*) FROM browse_items WHERE label = :label")
    fun observeCount(label: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM browse_items WHERE label = :label")
    suspend fun count(label: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<BrowseItemEntity>)

    @Query("DELETE FROM browse_items WHERE label = :label")
    suspend fun clear(label: String)

    /** Drops every page from [fromIndex] onward (used when refreshing a feed). */
    @Query("DELETE FROM browse_items WHERE label = :label AND orderIndex >= :fromIndex")
    suspend fun deleteFrom(label: String, fromIndex: Int)
}
