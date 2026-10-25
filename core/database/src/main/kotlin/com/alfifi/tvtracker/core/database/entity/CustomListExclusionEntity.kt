package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * One work the user pushed out of one smart list.
 *
 * A smart list is a query, not a set of rows, so there is nothing to delete when a work it brings
 * up is not wanted: the exclusion is a second, tiny fact stored beside the rules — «this work is
 * not for this list», kept until the user restores it. The rule set keeps deciding everything
 * else, so a hidden work never changes what the list means, only what it shows.
 *
 * No foreign key on purpose: the app deletes a list's rows in the same transaction, and an
 * explicit statement is cheaper than a cascading schema (no other table in this database declares
 * one).
 */
@Entity(
    tableName = "custom_list_exclusions",
    primaryKeys = ["listId", "mediaType", "mediaId"],
    indices = [Index("listId")],
)
data class CustomListExclusionEntity(
    val listId: Long,
    /** `movie` or `tv` — the same names the catalog and the library use. */
    val mediaType: String,
    val mediaId: Long,
    val createdAt: Long,
)
