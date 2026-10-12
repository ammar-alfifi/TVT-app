package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "api_cache",
    primaryKeys = ["cacheKey"],
    indices = [Index("expiresAt")],
)
data class ApiCacheEntity(
    val cacheKey: String,
    val payload: String,
    val fetchedAt: Long,
    val expiresAt: Long,
)
