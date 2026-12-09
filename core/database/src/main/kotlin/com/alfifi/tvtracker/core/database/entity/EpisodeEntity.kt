package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Tracked episode of a tracked series.
 *
 * Identity is the (show, season, episode) triple, never TMDB's [episodeId]: TMDB renumbers and
 * occasionally re-issues episode ids, and a row addressed by the season/episode the user actually
 * ticked must never split into a duplicate. [episodeId] is metadata that follows the listing, and
 * it is **null** whenever no listing was ever consulted (an import, a bulk un-check): a missing id
 * is an honest «unknown», never a placeholder that a later write could mistake for a real one.
 */
@Entity(
    tableName = "episodes",
    primaryKeys = ["showId", "mediaType", "season", "episode"],
    indices = [
        Index("watchedAt"),
        Index("showId"),
        // 31 → 32: the ratings hub and the artwork-repair pass filter on these.
        Index("isWatched"),
        Index("isLiked"),
        Index("userRating"),
    ],
)
data class EpisodeEntity(
    val episodeId: Long?,
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val title: String?,
    val isWatched: Boolean,
    val watchedAt: Long?,
    val userRating: Double?,
    /**
     * When the user last set [userRating] — the «تقييماتي» list dates a rated episode by it and
     * orders the episodes tab by recency. Null for a row that has never carried a rating.
     */
    val ratedAt: Long? = null,
    /** The user's like on this episode (the list sheet's toggle, per episode). */
    val isLiked: Boolean = false,
    /** Short episode review, same 500-character budget as a list item's review. */
    val review: String? = null,
    /** Episode count of the season when it was last touched; drives "completed seasons". */
    val seasonTotal: Int? = null,
    /**
     * TMDB still of this episode (16:9). Captured when the episode is marked watched, because the
     * watch log shows an episode's own image rather than the show's poster.
     */
    val stillPath: String? = null,
    /**
     * When the numbering source answered that this episode has no metadata to show — the spine
     * knows the number, the listing has nothing behind it. Stamped so a later pass does not ask
     * the same season again on every launch.
     */
    val noMetadataAt: Long? = null,
)
