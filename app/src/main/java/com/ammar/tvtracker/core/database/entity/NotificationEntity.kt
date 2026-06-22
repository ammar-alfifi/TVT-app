package com.ammar.tvtracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String? = null,
    @ColumnInfo(name = "media_id") val mediaId: Int? = null,
    @ColumnInfo(name = "media_type") val mediaType: String? = null,
    @ColumnInfo(name = "poster_path") val posterPath: String? = null,
    @ColumnInfo(name = "is_read") val isRead: Boolean = false,
    val priority: String = "normal",
    @ColumnInfo(name = "notif_type") val notifType: String = "general",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)
