package com.ammar.tvtracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "badges",
    indices = [Index(value = ["badge_key"], unique = true)],
)
data class BadgeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "badge_key") val badgeKey: String,
    @ColumnInfo(name = "badge_name") val badgeName: String,
    @ColumnInfo(name = "badge_icon") val badgeIcon: String? = null,
    @ColumnInfo(name = "badge_category") val badgeCategory: String = "general",
    val description: String? = null,
    val tier: String = "bronze",
    val points: Int = 10,
    @ColumnInfo(name = "earned_at") val earnedAt: Long = System.currentTimeMillis(),
)
