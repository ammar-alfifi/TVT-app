package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * A cached paging row for one browse query ([label] — see `BrowseFilters.label`).
 * The composite key keeps items of different queries and kinds apart; [orderIndex] preserves the
 * provider ordering so offline reads match the online feed exactly.
 */
@Entity(
    tableName = "browse_items",
    primaryKeys = ["label", "mediaType", "mediaId"],
    indices = [Index(value = ["label", "orderIndex"])],
)
data class BrowseItemEntity(
    val label: String,
    val orderIndex: Int,
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val overview: String?,
    val voteAverage: Double?,
    val releaseDate: String?,
    val fetchedAt: Long,
)
