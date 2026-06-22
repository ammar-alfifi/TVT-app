package com.ammar.tvtracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ratings",
    indices = [Index(value = ["list_id", "media_id", "media_type", "season_num", "episode_num", "is_movie_char"], unique = true)],
)
data class RatingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "list_id") val listId: String? = null,
    @ColumnInfo(name = "media_id") val mediaId: Int,
    @ColumnInfo(name = "media_type") val mediaType: String,
    val title: String,
    @ColumnInfo(name = "poster_path") val posterPath: String? = null,
    val rating: Float,
    val review: String? = null,
    @ColumnInfo(name = "is_liked") val isLiked: Boolean = false,
    @ColumnInfo(name = "is_watched") val isWatched: Boolean = false,
    @ColumnInfo(name = "watched_date") val watchedDate: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "season_num") val seasonNum: Int? = null,
    @ColumnInfo(name = "episode_num") val episodeNum: Int? = null,
    @ColumnInfo(name = "is_movie_char") val isMovieChar: Boolean? = null,
)
