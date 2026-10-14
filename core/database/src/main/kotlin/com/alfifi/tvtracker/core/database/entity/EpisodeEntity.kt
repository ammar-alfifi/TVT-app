package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/** Tracked episode of a tracked series. */
@Entity(
    tableName = "episodes",
    primaryKeys = ["episodeId", "showId", "mediaType"],
    indices = [Index("watchedAt"), Index("showId")],
)
data class EpisodeEntity(
    val episodeId: Long,
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val title: String?,
    val isWatched: Boolean,
    val watchedAt: Long?,
    val userRating: Double?,
    /** Episode count of the season when it was last touched; drives "completed seasons". */
    val seasonTotal: Int? = null,
)
