package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * The saved definition of one smart list.
 *
 * The definition owns no name, folder, cover or view setting — those stay in [CustomListEntity] —
 * and no item rows. A definition that could not be migrated keeps its original payload and is
 * marked for repair instead of being silently turned into a manual list or «كل الأعمال».
 */
@Entity(
    tableName = "smart_list_definitions",
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListDefinitionEntity(
    @PrimaryKey
    val listId: Long,
    val schemaVersion: Int,
    /** Versioned JSON payload owned by the data layer's codec. */
    val payload: String,
    val needsRepair: Boolean,
    /** The pre-migration JSON of a definition that needs repair, kept for diagnosis. */
    val sourcePayload: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One item pushed out of one smart list, keyed by its full legal identity.
 *
 * A work key is `movie:<id>` / `tv:<id>`; an episode key is `tv:<show>:s<season>:e<episode>`, the
 * same identity the rest of the app uses. Hiding one episode never hides its show or its siblings.
 */
@Entity(
    tableName = "smart_list_exclusions",
    primaryKeys = ["listId", "targetKey"],
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListExclusionEntity(
    val listId: Long,
    val targetKey: String,
    val createdAt: Long,
)
