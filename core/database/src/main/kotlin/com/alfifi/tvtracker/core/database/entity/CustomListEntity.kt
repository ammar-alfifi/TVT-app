package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A user-built custom list ("مُقتيلة" style folders), mirroring the web's customTabsManager. */
@Entity(
    tableName = "custom_lists",
    indices = [Index("sortOrder")],
)
data class CustomListEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val createdAt: Long,
    val sortOrder: Int,
)

/** Projection: a list plus how many items it holds (one cheap query for the lists grid). */
data class CustomListSummary(
    val id: Long,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val createdAt: Long,
    val sortOrder: Int,
    val itemCount: Int,
)

/** An item within a custom list, with an explicit order for drag & drop parity. */
@Entity(
    tableName = "custom_list_items",
    primaryKeys = ["listId", "mediaId", "mediaType"],
    indices = [Index("listId"), Index(value = ["listId", "position"])],
)
data class CustomListItemEntity(
    val listId: Long,
    val mediaId: Long,
    val mediaType: String,
    val position: Int,
    val titleSnapshot: String,
    val posterSnapshot: String?,
    val addedAt: Long,
)
