package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A cached IMDb rating keyed by the IMDb id (`tt…`). Filled from the published rating shards and
 * invalidated against `ratings/version.json` (see MODIFICATIONS §1).
 */
@Entity(tableName = "imdb_ratings", indices = [Index("fetchedAt")])
data class ImdbRatingEntity(
    @PrimaryKey val imdbId: String,
    val rating: Double,
    val votes: Int?,
    val source: String?,
    val fetchedAt: Long,
)

/**
 * TMDB id → IMDb id bridge. The mapping never changes, so rows are kept permanently (refreshed only
 * when previously unresolved).
 */
@Entity(tableName = "external_ids_cache", primaryKeys = ["mediaId", "mediaType"])
data class ExternalIdEntity(
    val mediaId: Long,
    val mediaType: String,
    val imdbId: String?,
    val fetchedAt: Long,
)

/**
 * Per-episode IMDb rating for a season. Also stores the episode IMDb id so a later refresh can query
 * the rating shards for that episode without re-discovering its id.
 */
@Entity(tableName = "episode_ratings", primaryKeys = ["showImdbId", "season", "episode"])
data class EpisodeRatingEntity(
    val showImdbId: String,
    val season: Int,
    val episode: Int,
    val imdbId: String?,
    val rating: Double?,
    val fetchedAt: Long,
)
