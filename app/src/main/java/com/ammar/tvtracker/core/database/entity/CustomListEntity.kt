package com.ammar.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_lists")
data class CustomListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val viewType: String = "cards",
    val contentType: String = "series",
    val detailsJson: String = "{}",
    val itemsJson: String = "[]",
    val type: String = "list",
    val parentId: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)
