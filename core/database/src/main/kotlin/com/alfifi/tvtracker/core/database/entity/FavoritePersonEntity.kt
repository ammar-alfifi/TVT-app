package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity

/** Favorites of persons (الممثل المفضل in the web). */
@Entity(
    tableName = "favorite_people",
    primaryKeys = ["personId"],
)
data class FavoritePersonEntity(
    val personId: Long,
    val name: String,
    val profilePath: String?,
    /** JSON array of already-seen work ids — the web's `last_checked_work_ids`. */
    val lastCheckedWorkIds: String = "[]",
    val addedAt: Long,
)
