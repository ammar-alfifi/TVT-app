package com.ammar.tvtracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: Int = 1,
    val username: String = "",
    @ColumnInfo(name = "password_hash") val passwordHash: String = "",
    @ColumnInfo(name = "profile_image") val profileImage: String? = null,
    @ColumnInfo(name = "cover_image") val coverImage: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)
