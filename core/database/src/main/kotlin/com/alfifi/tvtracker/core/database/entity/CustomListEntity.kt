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
    /** Comma list of visible row fields (MODIFICATIONS §2.3); null = all fields. */
    val fieldsConfig: String? = null,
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
    val fieldsConfig: String? = null,
)

/**
 * An item within a custom list, with an explicit order for drag & drop parity. The primary key is
 * `listId + itemKey`, where `itemKey` follows the web's key rules for all six kinds
 * (MODIFICATIONS §2.1/§2.2).
 */
@Entity(
    tableName = "custom_list_items",
    primaryKeys = ["listId", "itemKey"],
    indices = [Index("listId"), Index(value = ["listId", "position"])],
)
data class CustomListItemEntity(
    val listId: Long,
    val itemKey: String,
    val itemType: String,
    val position: Int,
    val title: String,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: String,
    val personalRating: Double? = null,
    val customImagePath: String? = null,
    val addedAt: Long,
)
