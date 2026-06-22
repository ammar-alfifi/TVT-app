package com.ammar.tvtracker.core.database.dao

import androidx.room.*
import com.ammar.tvtracker.core.database.entity.BadgeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BadgeDao {
    @Query("SELECT * FROM badges ORDER BY earned_at DESC")
    fun getAll(): Flow<List<BadgeEntity>>

    @Query("SELECT * FROM badges WHERE badge_category = :category ORDER BY earned_at DESC")
    fun getByCategory(category: String): Flow<List<BadgeEntity>>

    @Query("SELECT * FROM badges WHERE badge_key = :key LIMIT 1")
    suspend fun getByKey(key: String): BadgeEntity?

    @Query("SELECT * FROM badges WHERE badge_key IN (:keys)")
    suspend fun getByKeys(keys: List<String>): List<BadgeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(badge: BadgeEntity): Long

    @Query("SELECT COUNT(*) FROM badges")
    fun count(): Flow<Int>

    @Query("SELECT COALESCE(SUM(points), 0) FROM badges")
    suspend fun totalPoints(): Int

    @Query("SELECT COUNT(*) FROM badges WHERE badge_category = :category")
    suspend fun countByCategory(category: String): Int

    @Query("SELECT COUNT(*) FROM badges WHERE tier = :tier")
    suspend fun countByTier(tier: String): Int

    @Query("DELETE FROM badges WHERE badge_key = :key")
    suspend fun deleteByKey(key: String)
}
