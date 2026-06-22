package com.ammar.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "browse_cache")
data class BrowseCacheEntity(
    @PrimaryKey val key: String,
    val value: String,
    val timestamp: Long,
)
