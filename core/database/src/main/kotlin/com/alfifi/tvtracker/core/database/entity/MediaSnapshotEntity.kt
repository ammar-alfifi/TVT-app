package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.alfifi.tvtracker.core.database.entity.MediaType.MOVIE
import com.alfifi.tvtracker.core.database.entity.MediaType.SERIES

/** Movie or series; stored as its `mediaType` string for backup-serialization parity. */
enum class MediaType(val raw: String) {
    MOVIE("movie"),
    SERIES("tv");

    companion object {
        fun from(raw: String): MediaType = if (raw == SERIES.raw) SERIES else MOVIE
    }
}

/** A poster/title snapshot for a tracked or cached media item. */
@Entity(tableName = "media_snapshot")
data class MediaSnapshotEntity(
    @PrimaryKey(autoGenerate = false)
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
