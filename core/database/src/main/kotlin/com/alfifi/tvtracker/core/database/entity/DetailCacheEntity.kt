package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Offline-first cache for the details aggregate and per-season episode payloads. Unlike
 * [ApiCacheEntity] the payload is served regardless of age (so a title visited once stays readable
 * offline); [fetchedAt] only drives background refresh decisions.
 */
@Entity(
    tableName = "detail_cache",
    primaryKeys = ["cacheKey"],
    indices = [Index("fetchedAt")],
)
data class DetailCacheEntity(
    val cacheKey: String,
    val payload: String,
    val fetchedAt: Long,
)
