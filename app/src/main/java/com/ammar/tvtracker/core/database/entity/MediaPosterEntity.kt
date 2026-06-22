package com.ammar.tvtracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "media_posters",
    primaryKeys = ["media_type", "media_id", "season_num", "episode_num", "poster_type", "actor_id"],
    indices = [Index(value = ["media_type", "media_id", "season_num", "episode_num", "poster_type", "actor_id"], unique = true)],
)
data class MediaPosterEntity(
    @ColumnInfo(name = "media_type") val mediaType: String,
    @ColumnInfo(name = "media_id") val mediaId: Int,
    @ColumnInfo(name = "season_num") val seasonNum: Int = -1,
    @ColumnInfo(name = "episode_num") val episodeNum: Int = -1,
    @ColumnInfo(name = "poster_path") val posterPath: String,
    @ColumnInfo(name = "poster_type") val posterType: String = "",
    @ColumnInfo(name = "actor_id") val actorId: Int = 0,
)
