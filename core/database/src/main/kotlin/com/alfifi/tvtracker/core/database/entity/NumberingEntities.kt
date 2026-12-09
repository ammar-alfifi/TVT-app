package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity

/**
 * One episode number of a season's **spine** — the numbering the app counts and completes against.
 *
 * The composite primary key is the identity; [airDate] is the only other fact, and it belongs to
 * the numbered episode itself (TMDB's ISO date, null when unknown). Completion reads it so an
 * episode that has not aired yet cannot complete a season by having been ticked early. A row here
 * never says anything about the user's own marks, which stay in `episodes`.
 */
@Entity(
    tableName = "episode_numbers",
    primaryKeys = ["showId", "mediaType", "season", "episode"],
)
data class EpisodeNumberEntity(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    /** ISO air date (`yyyy-MM-dd`), null when the numbering source had no metadata for it. */
    val airDate: String? = null,
)

/**
 * The seal of one season's numbering: where the numbers came from, how many there are, and when
 * the answer may be trusted again.
 *
 * A row exists only for a season whose spine has been resolved, so an empty table means «nothing
 * has been sealed yet» and no counter changes because of it. [source] and [count] are written by
 * the resolver that owns the season; [state], [digest], [alignment], [sealedAt] and [recheckAt]
 * carry what that resolver learned about the answer's freshness and positional trust.
 */
@Entity(
    tableName = "season_numbering",
    primaryKeys = ["showId", "mediaType", "season"],
)
data class SeasonNumberingEntity(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    /** IMDb id of the show the numbers were resolved against; null when the show has none yet. */
    val showImdbId: String?,
    /** Which source answered (`db` store, or the explicit catalog fallback). */
    val source: String,
    /** How many episode numbers the season's spine holds. */
    val count: Int,
    /** Lifecycle of the seal, owned by the resolver that writes it. */
    val state: String?,
    /** Fingerprint of the ordered spine, so a re-resolve can tell «same numbers» from «new numbers». */
    val digest: String?,
    /** Positional trust between the numbering source and the metadata listing (resolver-owned). */
    val alignment: Int?,
    /** When the seal was written; null while a row is still being assembled. */
    val sealedAt: Long?,
    /** Earliest moment the seal may be re-resolved; null means «no schedule yet». */
    val recheckAt: Long?,
)
