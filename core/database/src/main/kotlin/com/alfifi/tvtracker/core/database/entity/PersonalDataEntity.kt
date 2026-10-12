package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Unlocked achievement badges, mirroring BADGES_CATALOG of the web. */
@Entity(tableName = "badges")
data class BadgeEntity(
    @PrimaryKey(autoGenerate = false)
    val badgeId: String,
    val tier: Int,
    val unlockedAt: Long,
)

/** Search history (fixed from the ephemeral search_results_ of the web). */
@Entity(tableName = "search_history", indices = [Index("searchedAt")])
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = false)
    val query: String,
    val searchedAt: Long,
)
