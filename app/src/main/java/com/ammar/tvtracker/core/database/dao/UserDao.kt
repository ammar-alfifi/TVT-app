package com.ammar.tvtracker.core.database.dao

import androidx.room.*
import com.ammar.tvtracker.core.database.entity.UserEntity

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE id = 1 LIMIT 1")
    suspend fun get(): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(user: UserEntity)

    @Query("UPDATE users SET profile_image = :url WHERE id = 1")
    suspend fun updateProfileImage(url: String?)

    @Query("UPDATE users SET cover_image = :url WHERE id = 1")
    suspend fun updateCoverImage(url: String?)

    @Query("DELETE FROM users")
    suspend fun delete()
}
