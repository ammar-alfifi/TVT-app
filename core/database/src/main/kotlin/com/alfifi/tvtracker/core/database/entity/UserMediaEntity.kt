package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import kotlinx.serialization.Serializable

/** A user-owned tracking/rating row for a single media item. */
@Entity(
    tableName = "user_media",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [Index("updatedAt"), Index("isInWatchlist")],
)
@Serializable
data class UserMediaEntity(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val userRating: Double?,
    val review: String?,
    val isLiked: Boolean,
    val isInWatchlist: Boolean,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
    /** Release date snapshot (`yyyy-MM-dd`), kept so the "classic movies" badge is offline-safe. */
    val releaseDate: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
