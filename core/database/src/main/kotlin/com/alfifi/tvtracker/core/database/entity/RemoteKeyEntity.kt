package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Generic paging cursor holder, used later by RemoteMediator (Stage 2). */
@Entity(tableName = "remote_keys")
data class RemoteKeyEntity(
    @PrimaryKey(autoGenerate = false)
    val label: String,
    val nextPage: Int?,
    val reachedEnd: Boolean,
    val createdAt: Long,
)
